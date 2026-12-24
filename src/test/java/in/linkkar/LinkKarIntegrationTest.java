package in.linkkar;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.assertj.core.api.Assertions.*;
@SpringBootTest @AutoConfigureMockMvc @ActiveProfiles("test") @TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class LinkKarIntegrationTest {
  @Autowired MockMvc mvc; @Autowired ObjectMapper json;
  String token(String email)throws Exception{
    var result=mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of("name","Test User","email",email,"password","long-test-password-123"))))
      .andExpect(status().isCreated()).andReturn();
    return json.readTree(result.getResponse().getContentAsString()).get("token").asText();
  }
  String bearer(String token){return "Bearer "+token;}
  String create(String token,String alias)throws Exception{
    return mvc.perform(post("/api/v1/urls").header("Authorization",bearer(token)).contentType(MediaType.APPLICATION_JSON)
      .content(json.writeValueAsString(Map.of("originalUrl","https://example.com/course","customAlias",alias))))
      .andExpect(status().isCreated()).andExpect(jsonPath("$.shortCode").doesNotExist()).andExpect(jsonPath("$.code").value(alias))
      .andReturn().getResponse().getContentAsString();
  }
  @Test @Order(1) void completeLifecycleAndOwnership()throws Exception{
    String first=token("first@example.com"), second=token("second@example.com");
    var result=json.readTree(create(first,"career"));
    long id=result.get("id").asLong();
    mvc.perform(get("/r/career")).andExpect(status().isFound()).andExpect(header().string("Location","https://example.com/course"));
    mvc.perform(get("/api/v1/urls/"+id+"/analytics").header("Authorization",bearer(first))).andExpect(status().isOk()).andExpect(jsonPath("$.totalClicks").value(1));
    mvc.perform(get("/api/v1/urls/"+id+"/analytics").header("Authorization",bearer(second))).andExpect(status().isNotFound());
    mvc.perform(delete("/api/v1/urls/"+id).header("Authorization",bearer(second))).andExpect(status().isNotFound());
    mvc.perform(post("/api/v1/urls").header("Authorization",bearer(first)).contentType(MediaType.APPLICATION_JSON).content("{\"originalUrl\":\"https://example.com\",\"customAlias\":\"career\"}")).andExpect(status().isConflict());
    mvc.perform(delete("/api/v1/urls/"+id).header("Authorization",bearer(first))).andExpect(status().isNoContent());
    mvc.perform(get("/r/career")).andExpect(status().isGone());
  }
  @Test @Order(2) void loginValidationAndAuthorization()throws Exception{
    String first=token("login@example.com");
    mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"login@example.com\",\"password\":\"long-test-password-123\"}")).andExpect(status().isOk()).andExpect(jsonPath("$.token").isNotEmpty());
    mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"login@example.com\",\"password\":\"wrong\"}")).andExpect(status().isUnauthorized());
    mvc.perform(get("/api/v1/urls")).andExpect(status().isUnauthorized());
    mvc.perform(post("/api/v1/urls").header("Authorization",bearer(first)).contentType(MediaType.APPLICATION_JSON).content("{\"originalUrl\":\"javascript:alert(1)\"}")).andExpect(status().isBadRequest());
    mvc.perform(post("/api/v1/urls").header("Authorization",bearer(first)).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of("originalUrl","https://example.com","expiresAt",Instant.now().minusSeconds(300).toString())))).andExpect(status().isBadRequest());
    mvc.perform(get("/r/missing")).andExpect(status().isNotFound());
  }
  @Test @Order(3) void generatedCodesAndAbuseReport()throws Exception{
    String t=token("generated@example.com");
    var body=mvc.perform(post("/api/v1/urls").header("Authorization",bearer(t)).contentType(MediaType.APPLICATION_JSON).content("{\"originalUrl\":\"https://example.org\"}")).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
    String code=json.readTree(body).get("code").asText();assertThat(code).matches("[a-zA-Z0-9]{8}");
    mvc.perform(post("/api/v1/reports").contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of("code",code,"reason","Example report")))).andExpect(status().isNoContent());
  }
}
