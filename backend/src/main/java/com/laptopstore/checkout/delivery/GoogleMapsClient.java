package com.laptopstore.checkout.delivery;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.*;
import org.apache.hc.client5.http.classic.methods.HttpGet;
import org.apache.hc.client5.http.classic.methods.HttpPost;
import org.apache.hc.client5.http.classic.methods.HttpUriRequestBase;
import org.apache.hc.client5.http.config.ConnectionConfig;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManagerBuilder;
import org.apache.hc.core5.http.ContentType;
import org.apache.hc.core5.http.io.entity.ByteArrayEntity;
import org.apache.hc.core5.util.Timeout;

/** One transport attempt per request, fixed production endpoints and bounded response/worker resources. */
public final class GoogleMapsClient implements AutoCloseable {
    static final String UNAVAILABLE="Dịch vụ tuyến đường chưa khả dụng. Vui lòng thử lại hoặc nhận tại cửa hàng.";
    static final String QUOTA="Dịch vụ tuyến đường đang hết quota. Vui lòng thử lại sau hoặc nhận tại cửa hàng.";
    static final class Failure extends RuntimeException {Failure(String reason){super(reason);}}
    private final GoogleDeliverySettings settings;
    private final CloseableHttpClient http;
    private final ExecutorService workers;
    private final ObjectMapper json=new ObjectMapper();
    private final URI geocoding,routes;
    public GoogleMapsClient(GoogleDeliverySettings settings){this(settings,URI.create("https://maps.googleapis.com/maps/api/geocode/json"),URI.create("https://routes.googleapis.com/directions/v2:computeRoutes"));}
    GoogleMapsClient(GoogleDeliverySettings settings,URI geocoding,URI routes){
        this.settings=settings;this.geocoding=geocoding;this.routes=routes;
        var timeout=Timeout.ofMilliseconds(settings.timeoutMillis());
        var connections=PoolingHttpClientConnectionManagerBuilder.create().setMaxConnTotal(settings.maxConcurrent()).setMaxConnPerRoute(settings.maxConcurrent())
            .setDefaultConnectionConfig(ConnectionConfig.custom().setConnectTimeout(Timeout.ofMilliseconds(Math.min(1000,settings.timeoutMillis()))).setSocketTimeout(timeout).build()).build();
        http=HttpClients.custom().disableAutomaticRetries().disableRedirectHandling().setConnectionManager(connections)
            .setDefaultRequestConfig(RequestConfig.custom().setConnectionRequestTimeout(timeout).setResponseTimeout(timeout).build()).build();
        workers=new ThreadPoolExecutor(settings.maxConcurrent(),settings.maxConcurrent(),0L,TimeUnit.MILLISECONDS,new ArrayBlockingQueue<>(settings.maxConcurrent()),task->{var thread=new Thread(task,"google-maps-http");thread.setDaemon(true);return thread;},new ThreadPoolExecutor.AbortPolicy());
    }
    JsonNode geocode(String address){
        var request=new HttpGet(URI.create(geocoding+"?address="+encode(address)+"&components=country%3AVN&region=vn&language=vi&key="+encode(settings.apiKey())));
        request.setHeader("Accept","application/json");return send(request);
    }
    JsonNode route(String destinationPlaceId){
        try{
            byte[] body=json.writeValueAsBytes(Map.of("origin",Map.of("placeId",settings.originPlaceId()),"destination",Map.of("placeId",destinationPlaceId),"travelMode","DRIVE","routingPreference","TRAFFIC_UNAWARE","computeAlternativeRoutes",false,"units","METRIC"));
            var request=new HttpPost(routes);request.setEntity(new ByteArrayEntity(body,ContentType.APPLICATION_JSON));request.setHeader("X-Goog-Api-Key",settings.apiKey());request.setHeader("X-Goog-FieldMask","routes.distanceMeters");return send(request);
        }catch(Failure failure){throw failure;}catch(Exception ignored){throw new Failure(UNAVAILABLE);}
    }
    private JsonNode send(HttpUriRequestBase request){
        Future<JsonNode> pending;
        try{pending=workers.submit(()->execute(request));}catch(RejectedExecutionException busy){throw new Failure(UNAVAILABLE);}
        try{return pending.get(settings.timeoutMillis(),TimeUnit.MILLISECONDS);}
        catch(TimeoutException timeout){request.cancel();pending.cancel(true);throw new Failure("Dịch vụ tuyến đường đang timeout. Vui lòng thử lại hoặc nhận tại cửa hàng.");}
        catch(InterruptedException interrupted){request.cancel();pending.cancel(true);Thread.currentThread().interrupt();throw new Failure(UNAVAILABLE);}
        catch(ExecutionException failure){request.cancel();if(failure.getCause() instanceof Failure sanitized)throw sanitized;throw new Failure(UNAVAILABLE);}
    }
    private JsonNode execute(HttpUriRequestBase request){
        try(var response=http.executeOpen(null,request,null)){
            if(response.getCode()==429)throw new Failure(QUOTA);if(response.getCode()!=200||response.getEntity()==null)throw new Failure(UNAVAILABLE);
            try(var stream=response.getEntity().getContent()){
                byte[] bytes=stream.readNBytes(65537);if(bytes.length>65536)throw new Failure(UNAVAILABLE);
                JsonNode result=json.readTree(bytes);if(result==null||!result.isObject())throw new Failure(UNAVAILABLE);
                if(result.has("error"))throw new Failure("RESOURCE_EXHAUSTED".equals(result.at("/error/status").asText())?QUOTA:UNAVAILABLE);
                return result;
            }
        }catch(Failure failure){throw failure;}catch(Exception ignored){throw new Failure(UNAVAILABLE);}
    }
    private static String encode(String value){return URLEncoder.encode(value,StandardCharsets.UTF_8);}
    @Override public void close(){workers.shutdownNow();try{http.close();}catch(Exception ignored){/* All upstream errors remain sanitized. */}}
}
