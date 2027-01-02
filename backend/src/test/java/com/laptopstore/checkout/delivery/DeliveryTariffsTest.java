package com.laptopstore.checkout.delivery;

import com.laptopstore.order.port.DeliverySnapshot.Method;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import static org.assertj.core.api.Assertions.*;

class DeliveryTariffsTest {
    private MockEnvironment env() { return new MockEnvironment().withProperty("app.delivery.provider", "GOOGLE"); }
    private DeliveryPolicy policy(MockEnvironment env) { return new DeliveryPolicy(env, address -> new RoadDistanceProvider.Route(4001L, null)); }

    @Test void customRatesDriveRoundingRangeEtaAndGoogleGridFromTheSameSource() {
        var env = env().withProperty("app.delivery.tariffs.standard.base-fee", "10000")
            .withProperty("app.delivery.tariffs.standard.included-meters", "4000")
            .withProperty("app.delivery.tariffs.standard.extra-per-km", "2000")
            .withProperty("app.delivery.tariffs.standard.max-meters", "6000")
            .withProperty("app.delivery.tariffs.standard.eta-label", "Ngày mai");
        var policy = policy(env);
        assertThat(policy.option(Method.STANDARD, 4000L, null).fee()).isEqualTo(10000);
        assertThat(policy.option(Method.STANDARD, 4001L, null).fee()).isEqualTo(12000);
        assertThat(policy.option(Method.STANDARD, 6000L, null).fee()).isEqualTo(14000);
        assertThat(policy.option(Method.STANDARD, 6001L, null).available()).isFalse();
        var issued = policy.resolve(Method.STANDARD, "Địa chỉ mẫu", UUID.randomUUID());
        assertThat(issued.etaLabel()).isEqualTo("Ngày mai");
        assertThat(policy.isCurrent(issued)).isTrue();
        var bad = new com.laptopstore.order.port.DeliverySnapshot(issued.quoteId(), issued.method(), issued.provider(), issued.originAddress(), issued.destinationAddress(), null, 15000, issued.etaLabel(), issued.policyVersion());
        assertThat(policy.isCurrent(bad)).isFalse();
    }
    @Test void policyFingerprintInvalidatesExistingQuotesOnRateEtaOrOriginIdentityChanges() {
        var original = policy(env()).resolve(Method.STANDARD, "Địa chỉ mẫu", UUID.randomUUID());
        for (var changed : new MockEnvironment[]{
            env().withProperty("app.delivery.tariffs.standard.base-fee", "21000"),
            env().withProperty("app.delivery.tariffs.express.eta-label", "Trong ngày"),
            env().withProperty("app.delivery.google.origin-place-id", "another-store")}) {
            assertThat(policy(changed).isCurrent(original)).isFalse();
        }
        assertThat(policy(env().withProperty("app.delivery.google.api-key", "rotated-secret")).isCurrent(original)).isTrue();
        assertThat(policy(env().withProperty("app.delivery.quote-ttl-seconds", "600")).isCurrent(original)).isTrue();
    }
    @Test void unsafeOrImpossibleConfigurationFailsBeforeQuoting() {
        String[][] invalid = {{"base-fee","0"},{"base-fee","9007199254740991"},{"extra-per-km","0"},
            {"extra-per-km","9223372036854775807"},{"included-meters","-1"},{"included-meters","50001"},
            {"max-meters","1000001"},{"max-meters","-1"},{"eta-label","   "},{"eta-label","x".repeat(121)}};
        for (var entry : invalid) assertThatThrownBy(() -> policy(env().withProperty("app.delivery.tariffs.standard."+entry[0], entry[1])))
            .as(entry[0]+"="+entry[1]).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> policy(env().withProperty("app.delivery.tariffs.pickup-eta-label", " "))).isInstanceOf(IllegalStateException.class);
    }
}
