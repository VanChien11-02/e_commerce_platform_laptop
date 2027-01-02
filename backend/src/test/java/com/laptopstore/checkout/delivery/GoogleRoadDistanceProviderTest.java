package com.laptopstore.checkout.delivery;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.concurrent.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import static org.assertj.core.api.Assertions.*;

class GoogleRoadDistanceProviderTest {
    private GoogleMapsStub stub;
    private GoogleDeliverySettings settings;
    private GoogleRoadDistanceProvider provider;
    @BeforeEach void setup() throws Exception {
        stub=new GoogleMapsStub();settings=new GoogleDeliverySettings(GoogleMapsStub.KEY,"ChIJ_SYNTHETIC_ORIGIN",500,20,200,2);
        provider=new GoogleRoadDistanceProvider(settings,new GoogleMapsClient(settings,stub.geocodeUri(),stub.routesUri()),new GoogleRequestBudget(1000,10000,Clock.systemUTC()));
    }
    @AfterEach void close(){provider.close();stub.close();}
    @Test void sendsEncodedVnAddressThenMinimalDrivingRouteBetweenPlaceIds() throws Exception {
        var result=provider.resolve("227 Nguyễn Văn Cừ & key=not-a-key, TP.HCM");assertThat(result.distanceMeters()).isEqualTo(12200);assertThat(result.reason()).isNull();assertThat(stub.requests).hasSize(2);
        var geo=stub.requests.get(0);assertThat(geo.method()).isEqualTo("GET");String decoded=URLDecoder.decode(geo.uri().getRawQuery(),StandardCharsets.UTF_8);
        assertThat(decoded).contains("components=country:VN","language=vi","region=vn");assertThat(geo.uri().getRawQuery()).contains("%26","%3D");
        assertThat(geo.uri().getRawQuery().split("&key=")).hasSize(2);
        var request=stub.requests.get(1);assertThat(request.method()).isEqualTo("POST");
        String mask=request.headers().entrySet().stream().filter(e->e.getKey().equalsIgnoreCase("X-Goog-FieldMask")).findFirst().orElseThrow().getValue().getFirst();assertThat(mask).isEqualTo("routes.distanceMeters");
        var body=new ObjectMapper().readTree(request.body());assertThat(body.at("/origin/placeId").asText()).isEqualTo("ChIJ_SYNTHETIC_ORIGIN");assertThat(body.at("/destination/placeId").asText()).isEqualTo("ChIJ_SYNTHETIC_DESTINATION");
        assertThat(body.path("travelMode").asText()).isEqualTo("DRIVE");assertThat(body.path("routingPreference").asText()).isEqualTo("TRAFFIC_UNAWARE");assertThat(body.path("computeAlternativeRoutes").asBoolean()).isFalse();assertThat(body.path("units").asText()).isEqualTo("METRIC");
    }
    @Test void imprecisePartialMultipleForeignAndMalformedGeocodesFailBeforeRoutes(){
        for(String body:new String[]{"{\"status\":\"ZERO_RESULTS\",\"results\":[]}",GoogleMapsStub.PRECISE.replace("\"partial_match\":false","\"partial_match\":true"),GoogleMapsStub.PRECISE.replace("ROOFTOP","APPROXIMATE"),GoogleMapsStub.PRECISE.replace("\"VN\"","\"US\""),GoogleMapsStub.PRECISE.replace("street_address","locality"),GoogleMapsStub.PRECISE.replace("ChIJ_SYNTHETIC_DESTINATION",""),"{\"status\":\"OK\",\"results\":[{},{}]}","not-json"}){
            stub.reset();stub.geocode=body;assertThat(provider.resolve("227 Nguyễn Văn Cừ, TP.HCM").distanceMeters()).isNull();assertThat(stub.requests).hasSize(1);
        }
    }
    @Test void absentInvalidOrAlternativeDistancesNeverBecomeFreeDelivery(){
        for(String body:new String[]{"{}","{\"routes\":[]}","{\"routes\":[{},{}]}","{\"routes\":[{}]}","{\"routes\":[{\"distanceMeters\":null}]}","{\"routes\":[{\"distanceMeters\":0}]}","{\"routes\":[{\"distanceMeters\":-1}]}","{\"routes\":[{\"distanceMeters\":1.5}]}","{\"routes\":[{\"distanceMeters\":\"5000\"}]}","{\"routes\":[{\"distanceMeters\":99999999999999999999999999}]}","{\"routes\":[{\"distanceMeters\":10000001}]}"}){
            stub.reset();stub.route=body;assertThat(provider.resolve("227 Nguyễn Văn Cừ, TP.HCM").distanceMeters()).isNull();assertThat(stub.requests).hasSize(2);
        }
    }
    @Test void vendorQuotaAuthServerAndMalformedErrorsAreRedactedWithoutRetry(){
        for(int code:new int[]{403,429,500,302}){stub.reset();stub.geocodeStatus=code;stub.geocode="{\"error_message\":\""+GoogleMapsStub.KEY+"\"}";var result=provider.resolve("227 Nguyễn Văn Cừ, TP.HCM");assertThat(result.distanceMeters()).isNull();assertThat(result.reason()).doesNotContain(GoogleMapsStub.KEY,"http");assertThat(stub.requests).hasSize(1);}
        stub.reset();stub.geocode="{\"status\":\"OVER_QUERY_LIMIT\",\"error_message\":\"secret\"}";assertThat(provider.resolve("227 Nguyễn Văn Cừ, TP.HCM").reason()).containsIgnoringCase("quota").doesNotContain("secret");
    }
    @Test void timeoutAndOversizedBodiesAreBoundedAndDoNotLeakRequestUrl(){
        stub.delayMs=800;long start=System.nanoTime();var result=provider.resolve("227 Nguyễn Văn Cừ, TP.HCM");assertThat(result.distanceMeters()).isNull();assertThat(result.reason()).doesNotContain(GoogleMapsStub.KEY,"http");assertThat(TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-start)).isLessThan(1500);
        stub.reset();stub.geocode="x".repeat(70000);assertThat(provider.resolve("227 Nguyễn Văn Cừ, TP.HCM").distanceMeters()).isNull();
    }
    @Test void timeoutAlsoCoversAResponseThatStallsAfterHeaders(){
        stub.bodyDelayMs=800;long start=System.nanoTime();assertThat(provider.resolve("227 Nguyễn Văn Cừ, TP.HCM").distanceMeters()).isNull();assertThat(TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-start)).isLessThan(1500);
    }
    @Test void transportDropNeverRetriesAnUpstreamGeocodingRequest(){
        stub.dropBeforeHeaders=true;assertThat(provider.resolve("227 Nguyễn Văn Cừ, TP.HCM").distanceMeters()).isNull();assertThat(stub.requests).hasSize(1);
    }
    @Test void localBudgetAndConcurrencyRejectBeforeSendingMoreRequests() throws Exception {
        var tiny=new GoogleRoadDistanceProvider(settings,new GoogleMapsClient(settings,stub.geocodeUri(),stub.routesUri()),new GoogleRequestBudget(2,2,Clock.systemUTC()));
        assertThat(tiny.resolve("227 Nguyễn Văn Cừ, TP.HCM").distanceMeters()).isNotNull();assertThat(tiny.resolve("227 Nguyễn Văn Cừ, TP.HCM").distanceMeters()).isNull();assertThat(stub.requests).hasSize(2);
        stub.reset();stub.delayMs=200;var singleSettings=new GoogleDeliverySettings(GoogleMapsStub.KEY,"ChIJ_SYNTHETIC_ORIGIN",1000,20,200,1);
        var single=new GoogleRoadDistanceProvider(singleSettings,new GoogleMapsClient(singleSettings,stub.geocodeUri(),stub.routesUri()),new GoogleRequestBudget(1000,10000,Clock.systemUTC()));var pool=Executors.newSingleThreadExecutor();
        try{var running=pool.submit(()->single.resolve("227 Nguyễn Văn Cừ, TP.HCM"));long until=System.nanoTime()+TimeUnit.SECONDS.toNanos(2);while(stub.requests.isEmpty()&&System.nanoTime()<until)Thread.sleep(10);assertThat(stub.requests).hasSize(1);assertThat(single.resolve("Địa chỉ đang chờ xử lý").distanceMeters()).isNull();assertThat(running.get(3,TimeUnit.SECONDS).distanceMeters()).isNotNull();assertThat(stub.requests).hasSize(2);}finally{pool.shutdownNow();}
    }
    @Test void shortAddressesUseNoQuotaAndConfigurationCannotExposeSecrets(){
        assertThat(provider.resolve("HCM").distanceMeters()).isNull();assertThat(stub.requests).isEmpty();assertThat(settings.toString()).doesNotContain(GoogleMapsStub.KEY);
        assertThatThrownBy(()->GoogleDeliverySettings.from(new MockEnvironment())).isInstanceOf(IllegalStateException.class);
    }
}
