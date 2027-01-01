package com.laptopstore.checkout.delivery;
import com.laptopstore.order.port.DeliverySnapshot.Method;
import jakarta.validation.constraints.Size;
import java.util.List;
public final class DeliveryDtos {
    private DeliveryDtos(){}
    public record OptionsRequest(@Size(max=1000) String shippingAddress){}
    public record Settings(String originAddress,String provider,String policyVersion,int quoteTtlSeconds,List<RoadDistanceProvider.Destination> destinations){}
    public record Option(Method method,String label,boolean available,Long fee,Long distanceMeters,String etaLabel,String reason){}
    public record Options(String shippingAddress,String provider,String policyVersion,List<Option> options){}
}
