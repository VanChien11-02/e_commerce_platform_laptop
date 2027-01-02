package com.laptopstore.checkout.delivery;
import java.util.List;
import java.util.Map;

/** Dữ liệu lab có nhãn mô phỏng; không phải tuyến đường đã được Google xác minh. */
public final class FixtureRoadDistanceProvider implements RoadDistanceProvider {
    private static final List<Destination> DESTINATIONS=List.of(
        new Destination("NEAR","Điểm mẫu gần · 2,4 km","Điểm lab A — TP.HCM"),
        new Destination("MEDIUM","Điểm mẫu trung bình · 12,2 km","Điểm lab B — TP.HCM"),
        new Destination("OVER_5KM","Biên làm tròn · 5.001 m","Điểm lab 5.001m — TP.HCM"),
        new Destination("OVER_20KM","Ngoài vùng giao nhanh · 20.001 m","Điểm lab 20.001m — TP.HCM"),
        new Destination("OUTSIDE","Ngoài vùng tiêu chuẩn · 50.001 m","Điểm lab ngoài vùng — TP.HCM"),
        new Destination("AMBIGUOUS","Địa chỉ mơ hồ","Điểm lab mơ hồ"),
        new Destination("NO_ROUTE","Không có đường đi","Điểm lab không có tuyến"),
        new Destination("TIMEOUT","Mô phỏng provider timeout","Điểm lab timeout"),
        new Destination("QUOTA","Mô phỏng provider hết quota","Điểm lab quota")
    );
    private static final Map<String,Long> METERS=Map.of("NEAR",2400L,"MEDIUM",12200L,"OVER_5KM",5001L,"OVER_20KM",20001L,"OUTSIDE",50001L);
    @Override public List<Destination> destinations(){return DESTINATIONS;}
    @Override public Route resolve(String address){
        for(var destination:DESTINATIONS)if(DeliveryPolicy.normalize(destination.address()).equalsIgnoreCase(address)){
            Long meters=METERS.get(destination.code());
            return new Route(meters,meters!=null?null:switch(destination.code()){
                case "AMBIGUOUS"->"Địa chỉ chưa rõ; hãy chọn lại địa điểm.";
                case "NO_ROUTE"->"Không tìm thấy tuyến đường bộ.";
                case "TIMEOUT"->"Dịch vụ tuyến đường đang timeout; hãy thử lại.";
                default->"Dịch vụ tuyến đường hết quota; chưa thể tính phí.";
            });
        }
        return new Route(null,address.isBlank()?"Chọn địa chỉ để tính phí giao hàng.":"Địa chỉ không nằm trong bộ tuyến mô phỏng; chưa thể xác định phí.");
    }
}
