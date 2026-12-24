package in.linkkar;
import java.net.URI;
import java.security.SecureRandom;
import java.sql.*;
import java.time.*;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
@Service
class LinkService {
  record Link(long id,long ownerId,String code,String destination,Instant createdAt,Instant expiresAt,boolean active,long clicks,String shortUrl,String status) {}
  record Daily(String date,long clicks) {}
  record Analytics(long totalClicks,List<Daily> daily) {}
  private static final String CHARS="0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz";
  private final SecureRandom random=new SecureRandom(); private final JdbcTemplate db; private final LinkCache cache; private final String base;
  LinkService(JdbcTemplate db, LinkCache cache,@Value("${linkkar.public-base-url}") String base){
    this.db=db;this.cache=cache;this.base=validateDestination(base).replaceAll("/+$","");
  }
  static String validateDestination(String raw){
    try {
      if(raw==null||raw.isBlank()||raw.length()>2048||raw.codePoints().anyMatch(c->Character.isISOControl(c)||Character.isWhitespace(c)))throw new IllegalArgumentException();
      URI u=URI.create(raw);
      String scheme=u.getScheme(),host=u.getHost();
      if(scheme==null||!(scheme.equalsIgnoreCase("http")||scheme.equalsIgnoreCase("https"))||host==null||u.getRawUserInfo()!=null)throw new IllegalArgumentException();
      String ascii=u.toASCIIString();
      if(ascii.length()>2048)throw new IllegalArgumentException();
      return ascii;
    }catch(IllegalArgumentException e){throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Enter a valid HTTP or HTTPS URL without credentials");}
  }
  String code(){StringBuilder b=new StringBuilder();for(int i=0;i<8;i++)b.append(CHARS.charAt(random.nextInt(CHARS.length())));return b.toString();}
  Link create(long owner,String raw,String alias,Instant expires){
    String url=validateDestination(raw);
    if(expires!=null&&(expires.isBefore(Instant.now().plusSeconds(1))||expires.isAfter(Instant.now().plus(366,java.time.temporal.ChronoUnit.DAYS))))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Expiration must be in the future, within 365 days");
    boolean custom=alias!=null&&!alias.isBlank();
    if(custom&&!alias.matches("[A-Za-z0-9_-]{3,32}"))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Alias must be 3–32 letters, numbers, underscores or hyphens");
    for(int attempt=0;attempt<8;attempt++){
      String code=custom?alias:code();
      try{db.update("INSERT INTO links(owner_id,code,destination,expires_at) VALUES (?,?,?,?)",owner,code,url,expires==null?null:OffsetDateTime.ofInstant(expires,ZoneOffset.UTC));return byCode(code);}
      catch(DuplicateKeyException e){if(custom)throw new ResponseStatusException(HttpStatus.CONFLICT,"That alias is already taken");}
    }
    throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"Could not generate a unique code; retry");
  }
  List<Link> list(long owner,int page,int size){
    return db.query("SELECT * FROM links WHERE owner_id=? ORDER BY created_at DESC,id DESC LIMIT ? OFFSET ?",this::map,owner,size,(long)page*size);
  }
  private Link byCode(String code){return db.query("SELECT * FROM links WHERE code=?",this::map,code).stream().findFirst().orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"Link not found"));}
  private Link owned(long owner,long id){return db.query("SELECT * FROM links WHERE id=? AND owner_id=?",this::map,id,owner).stream().findFirst().orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"Link not found"));}
  private Link map(ResultSet rs,int row)throws SQLException{
    Instant expires=instant(rs,"expires_at");boolean active=rs.getBoolean("active");String code=rs.getString("code");
    return new Link(rs.getLong("id"),rs.getLong("owner_id"),code,rs.getString("destination"),instant(rs,"created_at"),expires,active,rs.getLong("clicks"),base+"/r/"+code,!active?"DISABLED":expires!=null&&!expires.isAfter(Instant.now())?"EXPIRED":"ACTIVE");
  }
  private static Instant instant(ResultSet rs,String name)throws SQLException{OffsetDateTime value=rs.getObject(name,OffsetDateTime.class);return value==null?null:value.toInstant();}
  @Transactional
  public String redirect(String code){
    if(!code.matches("[A-Za-z0-9_-]{3,32}"))throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Link not found");
    var entry=cache.get(code).orElseGet(()->{
      Link link=byCode(code); if(!link.status().equals("ACTIVE"))throw new ResponseStatusException(HttpStatus.GONE,"Link expired or disabled");
      var result=new LinkCache.Entry(link.id(),link.destination(),link.expiresAt());cache.put(code,result);return result;
    });
    int updated=db.update("UPDATE links SET clicks=clicks+1 WHERE id=? AND active=TRUE AND (expires_at IS NULL OR expires_at>CURRENT_TIMESTAMP)",entry.id());
    if(updated==0){cache.evict(code);throw new ResponseStatusException(HttpStatus.GONE,"Link expired or disabled");}
    db.update("INSERT INTO click_events(link_id) VALUES (?)",entry.id());
    return entry.destination();
  }
  void disable(long owner,long id){
    Link link=owned(owner,id);db.update("UPDATE links SET active=FALSE WHERE id=? AND owner_id=?",id,owner);cache.evict(link.code());
  }
  Analytics analytics(long owner,long id,int days){
    Link link=owned(owner,id);LocalDate start=LocalDate.now(ZoneOffset.UTC).minusDays(days-1);
    var counts=new LinkedHashMap<String,Long>();for(int i=0;i<days;i++)counts.put(start.plusDays(i).toString(),0L);
    db.query("SELECT CAST(clicked_at AS DATE),COUNT(*) FROM click_events WHERE link_id=? AND clicked_at>=? GROUP BY CAST(clicked_at AS DATE)",(RowCallbackHandler) rs->{
      var day=rs.getObject(1,LocalDate.class).toString();long count=rs.getLong(2);counts.computeIfPresent(day,(k,v)->count);
    },id,start.atStartOfDay().atOffset(ZoneOffset.UTC));
    return new Analytics(link.clicks(),counts.entrySet().stream().map(e->new Daily(e.getKey(),e.getValue())).toList());
  }
  void report(String code,String reason){Link link=byCode(code);db.update("INSERT INTO abuse_reports(link_id,reason) VALUES (?,?)",link.id(),reason.strip());}
}
