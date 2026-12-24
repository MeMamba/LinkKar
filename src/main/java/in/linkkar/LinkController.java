package in.linkkar;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.net.URI;
import java.time.Instant;
import java.util.List;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
@RestController
class LinkController {
  record Create(@NotBlank @Size(max=2048) String originalUrl,@Size(max=32) String customAlias,Instant expiresAt){}
  record Report(@NotBlank @Size(max=32) String code,@NotBlank @Size(max=300) String reason){}
  private final LinkService links;private final RateLimiter limiter;
  LinkController(LinkService links,RateLimiter limiter){this.links=links;this.limiter=limiter;}
  private long owner(Jwt jwt){return Long.parseLong(jwt.getSubject());}
  @PostMapping("/api/v1/urls") @ResponseStatus(HttpStatus.CREATED)
  LinkService.Link create(@AuthenticationPrincipal Jwt jwt,@Valid @RequestBody Create body){
    limiter.check("create",jwt.getSubject(),30); return links.create(owner(jwt),body.originalUrl(),body.customAlias(),body.expiresAt());
  }
  @GetMapping("/api/v1/urls")
  List<LinkService.Link> list(@AuthenticationPrincipal Jwt jwt,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="25") int size){
    limiter.check("list",jwt.getSubject(),120);return links.list(owner(jwt),Math.max(0,page),Math.max(1,Math.min(100,size)));
  }
  @GetMapping("/api/v1/urls/{id}/analytics")
  LinkService.Analytics analytics(@AuthenticationPrincipal Jwt jwt,@PathVariable long id,@RequestParam(defaultValue="7") int days){
    limiter.check("analytics",jwt.getSubject(),120);return links.analytics(owner(jwt),id,Math.max(1,Math.min(30,days)));
  }
  @DeleteMapping("/api/v1/urls/{id}") @ResponseStatus(HttpStatus.NO_CONTENT)
  void disable(@AuthenticationPrincipal Jwt jwt,@PathVariable long id){limiter.check("disable",jwt.getSubject(),30);links.disable(owner(jwt),id);}
  @GetMapping("/r/{code}")
  ResponseEntity<Void> redirect(@PathVariable String code,HttpServletRequest req){
    limiter.check("redirect",req.getRemoteAddr(),300);
    return ResponseEntity.status(HttpStatus.FOUND).location(URI.create(links.redirect(code))).cacheControl(CacheControl.noStore()).build();
  }
  @PostMapping("/api/v1/reports") @ResponseStatus(HttpStatus.NO_CONTENT)
  void report(@Valid @RequestBody Report body,HttpServletRequest req){limiter.check("report",req.getRemoteAddr(),10);links.report(body.code(),body.reason());}
}
