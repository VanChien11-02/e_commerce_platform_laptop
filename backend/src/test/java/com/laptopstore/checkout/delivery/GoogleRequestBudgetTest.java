package com.laptopstore.checkout.delivery;
import java.time.*;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
class GoogleRequestBudgetTest {
    @Test void minuteResetsButDailyCapSurvivesUntilNextUtcDay(){
        var now=new AtomicReference<>(Instant.parse("2027-01-02T03:00:00Z"));Clock clock=new Clock(){public ZoneId getZone(){return ZoneOffset.UTC;}public Clock withZone(ZoneId zone){return this;}public Instant instant(){return now.get();}};
        var budget=new GoogleRequestBudget(2,4,clock);assertThat(budget.reserve(2)).isTrue();assertThat(budget.reserve(2)).isFalse();now.set(now.get().plusSeconds(61));assertThat(budget.reserve(2)).isTrue();now.set(now.get().plusSeconds(61));assertThat(budget.reserve(2)).isFalse();now.set(now.get().plusSeconds(86400));assertThat(budget.reserve(2)).isTrue();
    }
}
