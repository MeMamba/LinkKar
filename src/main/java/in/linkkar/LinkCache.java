package in.linkkar;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
@Component
class LinkCache {
  record Entry(long id,String destination,Instant expiresAt) {}
  private final boolean enabled; private final StringRedisTemplate redis; private final ObjectMapper json;
  LinkCache(@Value("${linkkar.redis-enabled}") boolean enabled,StringRedisTemplate redis,ObjectMapper json){this.enabled=enabled;this.redis=redis;this.json=json;}
  Optional<Entry> get(String code){
    if(!enabled)return Optional.empty();
    try { String value=redis.opsForValue().get("linkkar:destination:"+code); return value==null?Optional.empty():Optional.of(json.readValue(value,Entry.class)); }
    catch(Exception e){return Optional.empty();}
  }
  void put(String code,Entry entry){
    if(!enabled)return;
    try { long seconds=entry.expiresAt()==null?300:Math.min(300,Duration.between(Instant.now(),entry.expiresAt()).toSeconds());
      if(seconds>0)redis.opsForValue().set("linkkar:destination:"+code,json.writeValueAsString(entry),Duration.ofSeconds(seconds)); }
    catch(Exception ignored){}
  }
  void evict(String code){if(enabled)try{redis.delete("linkkar:destination:"+code);}catch(Exception ignored){}}
}
