package com.laptopstore.checkout;
import com.laptopstore.checkout.delivery.DeliveryPolicy;
import com.laptopstore.order.port.DeliverySnapshot;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import static org.assertj.core.api.Assertions.*;

class DeliveryPolicyTest {
    private DeliveryPolicy fixture(){var env=new MockEnvironment().withProperty("app.delivery.provider","FIXTURE");env.setActiveProfiles("it");return new DeliveryPolicy(env);}
    @Test void exactMeterBoundariesAndCeilingAreUsed(){
        var policy=fixture();
        assertThat(policy.option(DeliverySnapshot.Method.STANDARD,5000L,null).fee()).isEqualTo(20000);
        assertThat(policy.option(DeliverySnapshot.Method.STANDARD,5001L,null).fee()).isEqualTo(23000);
        assertThat(policy.option(DeliverySnapshot.Method.STANDARD,12200L,null).fee()).isEqualTo(44000);
        assertThat(policy.option(DeliverySnapshot.Method.EXPRESS,3000L,null).fee()).isEqualTo(35000);
        assertThat(policy.option(DeliverySnapshot.Method.EXPRESS,3001L,null).fee()).isEqualTo(40000);
        assertThat(policy.option(DeliverySnapshot.Method.EXPRESS,20000L,null).available()).isTrue();
        assertThat(policy.option(DeliverySnapshot.Method.EXPRESS,20001L,null).fee()).isNull();
        assertThat(policy.option(DeliverySnapshot.Method.STANDARD,50000L,null).available()).isTrue();
        assertThat(policy.option(DeliverySnapshot.Method.STANDARD,50001L,null).available()).isFalse();
    }
    @Test void unconfiguredProviderDoesNotOfferHomeDeliveryButAllowsPickup(){
        var policy=new DeliveryPolicy(new MockEnvironment());var options=policy.options("Any address");
        assertThat(options.options().get(0).fee()).isZero();assertThat(options.options().get(1).available()).isFalse();assertThat(options.options().get(1).fee()).isNull();
        assertThatThrownBy(()->policy.resolve(DeliverySnapshot.Method.STANDARD,"Any address",UUID.randomUUID())).hasMessage("DELIVERY_NOT_CONFIGURED");
    }
    @Test void fixturesRequireExplicitNonproductionProfile(){
        assertThatThrownBy(()->new DeliveryPolicy(new MockEnvironment().withProperty("app.delivery.provider","FIXTURE"))).isInstanceOf(IllegalStateException.class);
    }
    @Test void unknownDestinationNeverDefaultsToNearRoute(){
        var policy=fixture();var result=policy.options("not a fixture address");assertThat(result.options().get(1).available()).isFalse();
        assertThat(result.options().get(1).fee()).isNull();assertThat(policy.settings().destinations()).isNotEmpty();
    }
}
