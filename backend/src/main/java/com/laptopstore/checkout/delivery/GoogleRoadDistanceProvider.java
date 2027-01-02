package com.laptopstore.checkout.delivery;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.Set;
import java.util.concurrent.Semaphore;

public final class GoogleRoadDistanceProvider implements RoadDistanceProvider,AutoCloseable {
    private static final String REFINE="Địa chỉ chưa đủ rõ. Vui lòng nhập số nhà hoặc tòa nhà, đường, phường và tỉnh/thành phố tại Việt Nam.";
    private final GoogleMapsClient client;
    private final GoogleRequestBudget budget;
    private final Semaphore slots;
    public GoogleRoadDistanceProvider(GoogleDeliverySettings settings,GoogleMapsClient client,GoogleRequestBudget budget){this.client=client;this.budget=budget;slots=new Semaphore(settings.maxConcurrent());}
    @Override public Route resolve(String address){
        if(address==null||address.length()<10||address.length()>1000)return new Route(null,REFINE);
        if(!slots.tryAcquire())return new Route(null,"Đang có nhiều yêu cầu kiểm tra địa chỉ. Vui lòng thử lại sau.");
        try{
            if(!budget.reserve(2))return new Route(null,"Tạm hết lượt kiểm tra địa chỉ. Vui lòng thử lại sau hoặc nhận tại cửa hàng.");
            JsonNode geocode=client.geocode(address);String status=geocode.path("status").asText();
            if(Set.of("OVER_QUERY_LIMIT","OVER_DAILY_LIMIT").contains(status))return new Route(null,GoogleMapsClient.QUOTA);
            if(!status.equals("OK"))return new Route(null,status.equals("ZERO_RESULTS")?REFINE:GoogleMapsClient.UNAVAILABLE);
            JsonNode results=geocode.path("results");if(!results.isArray()||results.size()!=1)return new Route(null,REFINE);
            JsonNode result=results.get(0),partial=result.get("partial_match");String placeId=result.path("place_id").asText();
            if((partial!=null&&(!partial.isBoolean()||partial.booleanValue()))||!placeId.matches("[A-Za-z0-9_-]{5,300}")||!preciseVn(result))return new Route(null,REFINE);
            JsonNode routes=client.route(placeId).path("routes");if(!routes.isArray()||routes.size()!=1)return new Route(null,"Không tìm thấy tuyến đường bộ phù hợp cho địa chỉ này.");
            JsonNode distance=routes.get(0).path("distanceMeters");if(!distance.isIntegralNumber()||!distance.canConvertToLong()||distance.longValue()<=0||distance.longValue()>10000000)return new Route(null,GoogleMapsClient.UNAVAILABLE);
            return new Route(distance.longValue(),null);
        }catch(GoogleMapsClient.Failure failure){return new Route(null,failure.getMessage());}
        finally{slots.release();}
    }
    private static boolean preciseVn(JsonNode result){
        if(!Set.of("ROOFTOP","RANGE_INTERPOLATED").contains(result.at("/geometry/location_type").asText()))return false;
        if(!hasType(result.path("types"),"street_address")&&!hasType(result.path("types"),"premise")&&!hasType(result.path("types"),"subpremise"))return false;
        JsonNode components=result.path("address_components");if(!components.isArray())return false;int countries=0;
        for(JsonNode component:components)if(hasType(component.path("types"),"country")){countries++;if(!component.path("short_name").asText().equals("VN"))return false;}
        return countries==1;
    }
    private static boolean hasType(JsonNode types,String expected){if(!types.isArray())return false;for(JsonNode type:types)if(type.isTextual()&&type.textValue().equals(expected))return true;return false;}
    @Override public void close(){client.close();}
}
