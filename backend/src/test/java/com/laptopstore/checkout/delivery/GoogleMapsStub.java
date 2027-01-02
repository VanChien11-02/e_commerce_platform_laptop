package com.laptopstore.checkout.delivery;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Synthetic upstream only. Never contains a real key or makes external requests. */
public final class GoogleMapsStub implements AutoCloseable {
    public static final String KEY="synthetic-google-contract-key-only-12345";
    public static final String PRECISE="""
        {"status":"OK","results":[{"place_id":"ChIJ_SYNTHETIC_DESTINATION","types":["street_address"],"partial_match":false,"address_components":[{"types":["country"],"short_name":"VN"}],"geometry":{"location_type":"ROOFTOP"}}]}
        """;
    public record Request(String method,URI uri,Map<String,List<String>> headers,String body){}
    public final List<Request> requests=new CopyOnWriteArrayList<>();
    public volatile String geocode=PRECISE,route="{\"routes\":[{\"distanceMeters\":12200}]}";
    public volatile int geocodeStatus=200,routeStatus=200,delayMs=0,bodyDelayMs=0;
    public volatile boolean dropBeforeHeaders=false;
    private final HttpServer server;
    private final ExecutorService executor=Executors.newCachedThreadPool();
    public GoogleMapsStub() throws IOException {
        server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);server.setExecutor(executor);
        server.createContext("/geocode",exchange->respond(exchange,true));server.createContext("/routes",exchange->respond(exchange,false));server.start();
    }
    private void respond(HttpExchange exchange,boolean geo) throws IOException {
        try(exchange){requests.add(new Request(exchange.getRequestMethod(),exchange.getRequestURI(),Map.copyOf(exchange.getRequestHeaders()),new String(exchange.getRequestBody().readAllBytes(),StandardCharsets.UTF_8)));
            if(dropBeforeHeaders)return;
            if(delayMs>0)try{Thread.sleep(delayMs);}catch(InterruptedException stop){Thread.currentThread().interrupt();return;}
            byte[] data=(geo?geocode:route).getBytes(StandardCharsets.UTF_8);exchange.getResponseHeaders().set("Content-Type","application/json");
            if((geo?geocodeStatus:routeStatus)==302)exchange.getResponseHeaders().set("Location",routesUri().toString());
            exchange.sendResponseHeaders(geo?geocodeStatus:routeStatus,data.length);
            if(bodyDelayMs>0)try{Thread.sleep(bodyDelayMs);}catch(InterruptedException stop){Thread.currentThread().interrupt();return;}
            exchange.getResponseBody().write(data);
        }
    }
    public URI geocodeUri(){return URI.create("http://127.0.0.1:"+server.getAddress().getPort()+"/geocode");}
    public URI routesUri(){return URI.create("http://127.0.0.1:"+server.getAddress().getPort()+"/routes");}
    public void reset(){requests.clear();geocode=PRECISE;route="{\"routes\":[{\"distanceMeters\":12200}]}";geocodeStatus=200;routeStatus=200;delayMs=0;bodyDelayMs=0;dropBeforeHeaders=false;}
    @Override public void close(){server.stop(0);executor.shutdownNow();}
}
