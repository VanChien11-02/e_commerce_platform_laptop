package com.laptopstore.checkout;

import com.laptopstore.LaptopStoreApplication;
import com.laptopstore.order.port.OrderClock;
import com.laptopstore.payment.port.PaymentClock;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/** Test-classpath-only HTTP server for browser acceptance, never packaged in the application JAR. */
public final class QrBrowserPreview {
    private static Instant testNow(){
        try{Path file=Path.of(System.getenv("QR_PREVIEW_CLOCK_FILE"));return Instant.parse(Files.readString(file).trim()).plusMillis(Math.max(0,System.currentTimeMillis()-Files.getLastModifiedTime(file).toMillis()));}
        catch(Exception failure){throw new IllegalStateException("Browser acceptance clock unavailable",failure);}
    }
    public static void main(String[] ignored){
        String url=System.getenv("TEST_DB_URL"),schema=System.getenv("QR_PREVIEW_SCHEMA");
        if(url==null||!url.matches("jdbc:postgresql://[a-zA-Z0-9._-]+(:[0-9]{1,5})?/laptop_store_test")||schema==null||!schema.matches("qr_browser_[a-f0-9]{12}"))throw new IllegalStateException("Dedicated guarded test DB/schema required");
        testNow();
        new SpringApplication(LaptopStoreApplication.class,TimeConfig.class).run(
            "--spring.profiles.active=it","--server.address=127.0.0.3","--server.port=18082",
            "--spring.datasource.url="+url+"?currentSchema="+schema,"--spring.flyway.url="+url+"?currentSchema="+schema,
            "--spring.flyway.schemas="+schema,"--spring.flyway.default-schema="+schema,
            "--spring.flyway.user="+System.getenv("TEST_DB_USERNAME"),"--spring.flyway.password="+System.getenv("TEST_DB_PASSWORD"),
            "--app.delivery.provider=FIXTURE","--app.payment.scheduler.enabled=false","--app.mail.enabled=false");
    }
    @TestConfiguration(proxyBeanMethods=false)
    static class TimeConfig {
        @Bean @Primary OrderClock browserOrderClock(){return QrBrowserPreview::testNow;}
        @Bean @Primary PaymentClock browserPaymentClock(){return QrBrowserPreview::testNow;}
    }
}
