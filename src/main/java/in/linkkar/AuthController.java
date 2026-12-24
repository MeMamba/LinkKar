package in.linkkar;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Locale;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
@RestController
@RequestMapping("/api/v1/auth")
class AuthController {
  record Register(@NotBlank @Size(max=80) String name, @NotBlank @Email @Size(max=254) String email, @NotBlank @Size(min=12,max=72) String password) {}
  record Login(@NotBlank @Email @Size(max=254) String email, @NotBlank @Size(max=72) String password) {}
  record Account(long id,String name,String email,String hash) {}
  record Token(String token,String name,String email,long expiresIn) {}
  private final JdbcTemplate db; private final PasswordEncoder passwords; private final JwtEncoder jwt; private final RateLimiter limiter; private final String dummyHash;
  AuthController(JdbcTemplate db, PasswordEncoder passwords, JwtEncoder jwt, RateLimiter limiter) {
    this.db=db;this.passwords=passwords;this.jwt=jwt;this.limiter=limiter; this.dummyHash=passwords.encode("invalid-no-account-placeholder");
  }
  @PostMapping("/register") @ResponseStatus(HttpStatus.CREATED)
  Token register(@Valid @RequestBody Register body,HttpServletRequest req) {
    limiter.check("register",req.getRemoteAddr(),5);
    var email=body.email().strip().toLowerCase(Locale.ROOT);
    if(body.password().getBytes(StandardCharsets.UTF_8).length>72) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Password must be at most 72 UTF-8 bytes");
    try { db.update("INSERT INTO accounts(name,email,password_hash) VALUES (?,?,?)",body.name().strip(),email,passwords.encode(body.password())); }
    catch(DuplicateKeyException e){throw new ResponseStatusException(HttpStatus.CONFLICT,"Email already registered");}
    return token(find(email));
  }
  @PostMapping("/login")
  Token login(@Valid @RequestBody Login body,HttpServletRequest req) {
    limiter.check("login",req.getRemoteAddr(),15);
    var account=find(body.email().strip().toLowerCase(Locale.ROOT));
    boolean valid=body.password().getBytes(StandardCharsets.UTF_8).length<=72 && passwords.matches(body.password(),account==null?dummyHash:account.hash());
    if(account==null||!valid) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,"Invalid email or password");
    return token(account);
  }
  private Account find(String email) {
    return db.query("SELECT id,name,email,password_hash FROM accounts WHERE email=?",(rs,i)->new Account(rs.getLong(1),rs.getString(2),rs.getString(3),rs.getString(4)),email).stream().findFirst().orElse(null);
  }
  private Token token(Account a) {
    var now=Instant.now();
    var claims=JwtClaimsSet.builder().issuer(SecurityConfig.ISSUER).subject(Long.toString(a.id())).issuedAt(now).expiresAt(now.plusSeconds(3600)).build();
    return new Token(jwt.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(),claims)).getTokenValue(),a.name(),a.email(),3600);
  }
}
