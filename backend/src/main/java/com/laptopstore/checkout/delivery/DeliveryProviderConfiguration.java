package com.laptopstore.checkout.delivery;

import java.time.Clock;
import java.util.Locale;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;

@Configuration(proxyBeanMethods=false)
public class DeliveryProviderConfiguration {
    @Bean RoadDistanceProvider roadDistanceProvider(Environment env){return create(env);}
    static RoadDistanceProvider create(Environment env){
        return switch(env.getProperty("app.delivery.provider","NONE").trim().toUpperCase(Locale.ROOT)){
            case "NONE"->address->new RoadDistanceProvider.Route(null,"Chưa cấu hình dịch vụ tuyến đường; có thể nhận tại cửa hàng.");
            case "FIXTURE"->{if(!env.acceptsProfiles(Profiles.of("dev","it")))throw new IllegalStateException("Delivery FIXTURE chỉ được bật tường minh trong dev/it.");yield new FixtureRoadDistanceProvider();}
            case "GOOGLE"->{var settings=GoogleDeliverySettings.from(env);yield new GoogleRoadDistanceProvider(settings,new GoogleMapsClient(settings),new GoogleRequestBudget(settings.maxPerMinute(),settings.maxPerDay(),Clock.systemUTC()));}
            default->throw new IllegalStateException("Provider delivery chưa hỗ trợ. Không tự fallback sang miễn phí.");
        };
    }
}
