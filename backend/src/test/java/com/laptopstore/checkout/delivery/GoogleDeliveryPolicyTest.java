package com.laptopstore.checkout.delivery;
import com.laptopstore.order.port.DeliverySnapshot;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import static org.assertj.core.api.Assertions.*;
class GoogleDeliveryPolicyTest {
    @Test void storesOnlyMerchantFeeAndValidatesTariffVersionWithoutRetainingGoogleDistance(){
        var env=new MockEnvironment().withProperty("app.delivery.provider","GOOGLE");var policy=new DeliveryPolicy(env,address->new RoadDistanceProvider.Route(5001L,null));
        var quote=policy.resolve(DeliverySnapshot.Method.STANDARD,"227 Nguyễn Văn Cừ, TP.HCM",UUID.randomUUID());assertThat(quote.distanceMeters()).isNull();assertThat(quote.fee()).isEqualTo(23000);assertThat(policy.isCurrent(quote)).isTrue();
        var badFee=new DeliverySnapshot(quote.quoteId(),quote.method(),quote.provider(),quote.originAddress(),quote.destinationAddress(),null,22000,quote.etaLabel(),quote.policyVersion());assertThat(policy.isCurrent(badFee)).isFalse();
        var rawDistance=new DeliverySnapshot(quote.quoteId(),quote.method(),quote.provider(),quote.originAddress(),quote.destinationAddress(),5001L,quote.fee(),quote.etaLabel(),quote.policyVersion());assertThat(policy.isCurrent(rawDistance)).isFalse();
    }
    @Test void googleFactoryFailsWithoutSecretOrOriginWhileDefaultNoneNeedsNeither(){
        assertThatThrownBy(()->DeliveryProviderConfiguration.create(new MockEnvironment().withProperty("app.delivery.provider","GOOGLE"))).isInstanceOf(IllegalStateException.class);
        assertThat(DeliveryProviderConfiguration.create(new MockEnvironment()).resolve("address").distanceMeters()).isNull();
    }
}
