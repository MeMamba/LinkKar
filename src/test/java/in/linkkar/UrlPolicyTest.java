package in.linkkar;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
class UrlPolicyTest {
 @Test void permitsHttpAndHttps(){assertThat(LinkService.validateDestination("https://example.com/path?x=1")).isEqualTo("https://example.com/path?x=1");assertThat(LinkService.validateDestination("http://example.org")).isEqualTo("http://example.org");}
 @Test void rejectsUnsafeDestinations(){for(String url:new String[]{"javascript:alert(1)","data:text/html,test","//example.com","https://user:pass@example.com","https://example.com/a\nb","https://example.com/a b","file:///etc/passwd"}) assertThatThrownBy(()->LinkService.validateDestination(url)).isInstanceOf(org.springframework.web.server.ResponseStatusException.class);}
}
