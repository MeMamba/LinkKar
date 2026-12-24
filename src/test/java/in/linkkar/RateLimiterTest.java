package in.linkkar;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import static org.assertj.core.api.Assertions.*;
class RateLimiterTest {
 @Test void rejectsBeyondLimitAndSeparatesSubjects(){
   RateLimiter limiter=new RateLimiter(false,null);
   limiter.check("create","one",2);limiter.check("create","one",2);
   assertThatThrownBy(()->limiter.check("create","one",2)).isInstanceOf(ResponseStatusException.class);
   assertThatCode(()->limiter.check("create","two",2)).doesNotThrowAnyException();
 }
}
