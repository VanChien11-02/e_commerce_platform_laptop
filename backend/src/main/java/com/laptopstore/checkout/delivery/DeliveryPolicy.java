package com.laptopstore.checkout.delivery;

import com.laptopstore.checkout.exception.CheckoutErrorCode;
import com.laptopstore.common.exception.AppException;
import com.laptopstore.order.port.DeliverySnapshot;
import com.laptopstore.order.port.DeliverySnapshot.Method;
import java.text.Normalizer;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.core.env.Environment;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DeliveryPolicy {
    private final String origin,provider,version;
    private final int ttl;
    private final RoadDistanceProvider routes;
    private final DeliveryTariffs tariffs;
    public DeliveryPolicy(Environment env){this(env,DeliveryProviderConfiguration.create(env));}
    @Autowired public DeliveryPolicy(Environment env,RoadDistanceProvider routes){
        origin=normalize(env.getProperty("app.delivery.origin-address","227 Nguyễn Văn Cừ, TP.HCM"));
        provider=env.getProperty("app.delivery.provider","NONE").trim().toUpperCase(java.util.Locale.ROOT);
        String rawVersion=env.getProperty("app.delivery.policy-version","sample-2027-01-v1");
        ttl=env.getProperty("app.delivery.quote-ttl-seconds",Integer.class,300);
        if(origin.isBlank()||origin.length()>1000||rawVersion.isBlank()||rawVersion.length()>64||ttl<30||ttl>900)throw new IllegalStateException("Cấu hình delivery không hợp lệ.");
        tariffs=DeliveryTariffs.from(env);
        version=tariffs.version(rawVersion,origin,provider,env.getProperty("app.delivery.google.origin-place-id","").trim());
        this.routes=routes;
    }
    public static String normalize(String value){return value==null?"":Normalizer.normalize(value.trim().replaceAll("[\\s\\p{Z}]+"," "),Normalizer.Form.NFC);}
    public int ttlSeconds(){return ttl;}
    public DeliveryTariffs tariffs(){return tariffs;}
    public DeliveryDtos.Settings settings(){return new DeliveryDtos.Settings(origin,provider,version,ttl,routes.destinations());}
    @Transactional(propagation=Propagation.NEVER)
    public DeliveryDtos.Options options(String address){
        String normalized=normalize(address);var route=routes.resolve(normalized);
        return new DeliveryDtos.Options(normalized,provider,version,List.of(option(Method.PICKUP,null,null),option(Method.STANDARD,route.distanceMeters(),route.reason()),option(Method.EXPRESS,route.distanceMeters(),route.reason())));
    }
    public DeliveryDtos.Option option(Method method,Long meters,String reason){
        if(method==Method.PICKUP)return new DeliveryDtos.Option(method,"Nhận tại cửa hàng",true,0L,null,tariffs.pickupEtaLabel(),null);
        boolean standard=method==Method.STANDARD;var tariff=tariffs.home(method);long max=tariff.maxMeters();
        boolean available=meters!=null&&meters>=0&&meters<=max;
        Long fee=available?tariff.fee(meters):null;
        return new DeliveryDtos.Option(method,standard?"Giao tiêu chuẩn":"Giao nhanh",available,fee,meters,tariff.etaLabel(),available?null:meters!=null&&meters>max?"Địa chỉ ngoài vùng phục vụ.":reason==null?"Chưa có tuyến đường hợp lệ.":reason);
    }
    @Transactional(propagation=Propagation.NEVER)
    public DeliverySnapshot resolve(Method method,String address,UUID quoteId){
        if(method==Method.PICKUP)return new DeliverySnapshot(quoteId,method,"STORE",origin,origin,null,0,option(method,null,null).etaLabel(),version);
        if(provider.equals("NONE"))throw new AppException(CheckoutErrorCode.DELIVERY_NOT_CONFIGURED);
        String normalized=normalize(address);var route=routes.resolve(normalized);var option=option(method,route.distanceMeters(),route.reason());
        if(!option.available())throw new AppException(CheckoutErrorCode.DELIVERY_UNAVAILABLE,Map.of("shippingAddress",option.reason()));
        // Google route content stays transient; the merchant's issued price is the persisted contract.
        return new DeliverySnapshot(quoteId,method,provider,origin,normalized,provider.equals("GOOGLE")?null:route.distanceMeters(),option.fee(),option.etaLabel(),version);
    }
    public boolean isCurrent(DeliverySnapshot value){
        if(value==null||!version.equals(value.policyVersion())||!origin.equals(value.originAddress()))return false;
        if(provider.equals("GOOGLE")&&value.method()!=Method.PICKUP){
            if(!"GOOGLE".equals(value.provider())||value.distanceMeters()!=null||(value.method()!=Method.STANDARD&&value.method()!=Method.EXPRESS))return false;
            var tariff=tariffs.home(value.method());
            return tariff.acceptsFee(value.fee())&&tariff.etaLabel().equals(value.etaLabel());
        }
        var option=option(value.method(),value.distanceMeters(),null);
        return option.available()&&option.fee()==value.fee()&&option.etaLabel().equals(value.etaLabel())
            && (value.method()==Method.PICKUP?"STORE".equals(value.provider())&&origin.equals(value.destinationAddress()):provider.equals(value.provider())&&!provider.equals("NONE"));
    }
}
