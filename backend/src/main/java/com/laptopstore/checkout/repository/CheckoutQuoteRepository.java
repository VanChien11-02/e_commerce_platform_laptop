package com.laptopstore.checkout.repository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.laptopstore.checkout.dto.CheckoutQuote;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class CheckoutQuoteRepository {
    public record Stored(CheckoutQuote quote,Instant expiresAt,Long orderId){}
    private final JdbcTemplate jdbc;private final ObjectMapper json;
    public CheckoutQuoteRepository(JdbcTemplate jdbc,ObjectMapper json){this.jdbc=jdbc;this.json=json;}
    public void save(Long userId,CheckoutQuote quote){
        try{jdbc.update("INSERT INTO checkout_quotes(id,user_id,payload,created_at,expires_at) VALUES (?,?,?::jsonb,?,?)",quote.quoteId(),userId,json.writeValueAsString(quote),Timestamp.from(quote.serverNow()),Timestamp.from(quote.expiresAt()));}
        catch(JsonProcessingException failure){throw new IllegalStateException("Cannot serialize issued checkout quote",failure);}
    }
    public Optional<Stored> lock(Long userId,UUID id){
        return jdbc.query("SELECT payload::text,expires_at,order_id FROM checkout_quotes WHERE id=? AND user_id=? FOR UPDATE",(rs,row)->{
            try{return new Stored(json.readValue(rs.getString(1),CheckoutQuote.class),rs.getTimestamp(2).toInstant(),rs.getObject(3,Long.class));}
            catch(JsonProcessingException failure){throw new IllegalStateException("Cannot read issued checkout quote",failure);}
        },id,userId).stream().findFirst();
    }
    public void consume(UUID id,Long orderId){jdbc.update("UPDATE checkout_quotes SET order_id=? WHERE id=? AND order_id IS NULL",orderId,id);}
}
