package in.linkkar;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
@Component
class RateLimiter {
  private final boolean redisEnabled;
  private final StringRedisTemplate redis;
  private final ConcurrentHashMap<String, Window> local = new ConcurrentHashMap<>();
  private record Window(long minute, AtomicLong count) {}
  private static final DefaultRedisScript<Long> SCRIPT = new DefaultRedisScript<>(
      "local n=redis.call('INCR',KEYS[1]); if n==1 then redis.call('EXPIRE',KEYS[1],65) end; return n", Long.class);
  RateLimiter(@Value("${linkkar.redis-enabled}") boolean enabled, StringRedisTemplate redis) { this.redisEnabled=enabled; this.redis=redis; }
  void check(String scope, String subject, int limit) {
    long minute=Instant.now().getEpochSecond()/60;
    String key=scope+":"+subject;
    long count;
    if (redisEnabled) {
      try { Long result=redis.execute(SCRIPT, List.of("linkkar:rate:"+key+":"+minute)); if(result==null) throw new IllegalStateException(); count=result; }
      catch (RuntimeException e) { throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"Rate limiter unavailable; try again shortly"); }
    } else {
      if (local.size()>10000) {
        local.entrySet().removeIf(e -> e.getValue().minute()!=minute);
        if(local.size()>10000 && !local.containsKey(key)) throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,"Rate limit reached");
      }
      count=local.compute(key,(k,w)->w==null||w.minute()!=minute?new Window(minute,new AtomicLong(1)):new Window(minute,new AtomicLong(w.count().incrementAndGet()))).count().get();
    }
    if(count>limit) throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,"Rate limit reached; retry next minute");
  }
}
