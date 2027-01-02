package com.laptopstore.checkout.delivery;

import com.laptopstore.LaptopStoreApplication;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Isolated browser evidence using a local synthetic upstream. Not included in production JAR. */
public final class GoogleBrowserPreview {
    public static void main(String[] ignored){
        String url=System.getenv("TEST_DB_URL"),schema=System.getenv("GOOGLE_PREVIEW_SCHEMA");
        if(url==null||!url.matches("jdbc:postgresql://127\\.0\\.0\\.1:55434/laptop_store_test")||schema==null||!schema.matches("google_browser_[a-f0-9]{12}"))throw new IllegalStateException("Dedicated test database/schema required");
        new SpringApplication(LaptopStoreApplication.class,LocalGoogle.class).run("--spring.profiles.active=it","--server.address=127.0.0.3","--server.port=18082",
            "--spring.datasource.url="+url+"?currentSchema="+schema,"--spring.flyway.url="+url+"?currentSchema="+schema,"--spring.flyway.schemas="+schema,"--spring.flyway.default-schema="+schema,
            "--spring.flyway.user="+System.getenv("TEST_DB_USERNAME"),"--spring.flyway.password="+System.getenv("TEST_DB_PASSWORD"),
            "--app.delivery.provider=GOOGLE","--app.delivery.google.api-key="+GoogleMapsStub.KEY,"--app.delivery.google.origin-place-id=ChIJ_SYNTHETIC_ORIGIN","--app.payment.scheduler.enabled=false","--app.mail.enabled=false");
    }
    @TestConfiguration(proxyBeanMethods=false) static class LocalGoogle {
        @Bean(destroyMethod="close") GoogleMapsStub upstream() throws Exception{return new GoogleMapsStub();}
        @Bean @Primary RoadDistanceProvider syntheticGoogle(GoogleMapsStub upstream){
            var settings=new GoogleDeliverySettings(GoogleMapsStub.KEY,"ChIJ_SYNTHETIC_ORIGIN",1000,1000,10000,2);
            var provider=new GoogleRoadDistanceProvider(settings,new GoogleMapsClient(settings,upstream.geocodeUri(),upstream.routesUri()),new GoogleRequestBudget(1000,10000,Clock.systemUTC()));
            return address->{
                if(TransactionSynchronizationManager.isActualTransactionActive())throw new IllegalStateException("Unexpected network call under DB locks");
                try{String mode=Files.readString(Path.of(System.getenv("GOOGLE_PREVIEW_MODE_FILE"))).trim();upstream.geocode=mode.equals("PARTIAL")?GoogleMapsStub.PRECISE.replace("\"partial_match\":false","\"partial_match\":true"):GoogleMapsStub.PRECISE;upstream.geocodeStatus=mode.equals("QUOTA")?429:200;upstream.route="{\"routes\":[{\"distanceMeters\":"+(mode.equals("NEAR")?5001:12200)+"}]}";}
                catch(Exception failure){throw new IllegalStateException("Synthetic Google mode unavailable",failure);}
                return provider.resolve(address);
            };
        }
    }
}
