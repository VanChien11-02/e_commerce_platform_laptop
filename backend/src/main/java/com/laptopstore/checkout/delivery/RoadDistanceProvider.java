package com.laptopstore.checkout.delivery;
import java.util.List;
public interface RoadDistanceProvider {
    record Route(Long distanceMeters,String reason) {}
    record Destination(String code,String label,String address) {}
    Route resolve(String normalizedAddress);
    default List<Destination> destinations(){return List.of();}
}
