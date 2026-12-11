package bo.edu.unitepc.sisa.infrastructure.gateway;

import bo.edu.unitepc.sisa.api.dto.gateway.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Spring RestClient-based Gateway Client for the UNITEPC Central Gateway APIs (https://gw-dev.unitepc.solutions).
 * Implements thread-safe M2M OAuth2 client credentials authentication with proactive auto-renewal (30s buffer).
 *
 * @author GentleAI SISA Architecture Team
 */
@Component
public class UnitepcGatewayClient {

    private static final Logger log = LoggerFactory.getLogger(UnitepcGatewayClient.class);
    private static final int RENEWAL_BUFFER_SECONDS = 30;
    private static final int DEFAULT_TTL_SECONDS = 300;

    private final RestClient restClient;
    private final String baseUrl;
    private final String clientId;
    private final String clientSecret;
    private final String requestClientId;
    private final String tokenEndpoint;

    private final Object tokenLock = new Object();
    private volatile String cachedToken;
    private volatile Instant tokenExpiresAt = Instant.MIN;

    @org.springframework.beans.factory.annotation.Autowired
    public UnitepcGatewayClient(
            @Value("${app.unitepc.gateway.base-url:https://gw-dev.unitepc.solutions}") String baseUrl,
            @Value("${app.unitepc.gateway.client-id:dev-syseng-research}") String clientId,
            @Value("${app.unitepc.gateway.client-secret:1XqjSsWL01xegB12z3mGKpF6eeFQLsZd}") String clientSecret,
            @Value("${app.unitepc.gateway.request-client-id:sea-evaluaciones}") String requestClientId,
            @Value("${app.unitepc.gateway.token-endpoint:/auth/token}") String tokenEndpoint,
            @Value("${app.unitepc.gateway.connect-timeout-ms:5000}") int connectTimeoutMs,
            @Value("${app.unitepc.gateway.read-timeout-ms:10000}") int readTimeoutMs) {
        this.baseUrl = baseUrl;
        this.clientId = clientId;
        this.clientSecret = clientSecret;
        this.requestClientId = requestClientId;
        this.tokenEndpoint = tokenEndpoint;
        org.springframework.http.client.SimpleClientHttpRequestFactory requestFactory =
                new org.springframework.http.client.SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(java.time.Duration.ofMillis(Math.max(1000, connectTimeoutMs)));
        requestFactory.setReadTimeout(java.time.Duration.ofMillis(Math.max(1000, readTimeoutMs)));
        this.restClient = RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(requestFactory)
                .defaultHeader(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE)
                .build();
    }

    /**
     * Alternative constructor for testing and manual instantiation with explicit requestClientId.
     */
    public UnitepcGatewayClient(
            String baseUrl,
            String clientId,
            String clientSecret,
            String requestClientId,
            String tokenEndpoint,
            RestClient restClient) {
        this.baseUrl = baseUrl;
        this.clientId = clientId;
        this.clientSecret = clientSecret;
        this.requestClientId = requestClientId;
        this.tokenEndpoint = tokenEndpoint;
        this.restClient = restClient;
    }

    /**
     * Backwards-compatible alternative constructor for testing.
     */
    public UnitepcGatewayClient(
            String baseUrl,
            String clientId,
            String clientSecret,
            String tokenEndpoint,
            RestClient restClient) {
        this(baseUrl, clientId, clientSecret, "sea-evaluaciones", tokenEndpoint, restClient);
    }

    /**
     * Retrieves a valid OAuth2 Bearer token, renewing proactively if expiring within 30 seconds.
     * Thread-safe double-checked locking ensures only one remote token request occurs at a time.
     *
     * @return Valid OAuth2 Bearer token
     */
    public String getToken() {
        if (isTokenValid()) {
            return this.cachedToken;
        }

        synchronized (this.tokenLock) {
            if (isTokenValid()) {
                return this.cachedToken;
            }
            log.info("Requesting new OAuth2 token from UNITEPC Gateway: {}{}", this.baseUrl, this.tokenEndpoint);
            try {
                org.springframework.util.MultiValueMap<String, String> form = new org.springframework.util.LinkedMultiValueMap<>();
                form.add("grant_type", "client_credentials");
                form.add("client_id", this.clientId);
                form.add("client_secret", this.clientSecret);

                TokenResponseDto response = this.restClient.post()
                        .uri(this.tokenEndpoint)
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .body(form)
                        .retrieve()
                        .body(TokenResponseDto.class);

                if (response != null && response.accessToken() != null) {
                    this.cachedToken = response.accessToken();
                    int expiresIn = (response.expiresIn() != null && response.expiresIn() > 0)
                            ? response.expiresIn()
                            : DEFAULT_TTL_SECONDS;
                    this.tokenExpiresAt = Instant.now().plusSeconds(expiresIn);
                    log.info("OAuth2 token successfully obtained. Expires in {}s (valid until {})",
                            expiresIn, this.tokenExpiresAt);
                    return this.cachedToken;
                } else {
                    throw new IllegalStateException("Gateway returned empty token payload");
                }
            } catch (Exception ex) {
                log.error("Failed to obtain OAuth2 token from gateway {}: {}", this.baseUrl, ex.getMessage());
                throw new RuntimeException("Gateway authentication failure: " + ex.getMessage(), ex);
            }
        }
    }

    /**
     * Checks if current token is non-null and not within the 30-second expiration buffer.
     */
    public boolean isTokenValid() {
        return this.cachedToken != null &&
                Instant.now().plusSeconds(RENEWAL_BUFFER_SECONDS).isBefore(this.tokenExpiresAt);
    }

    /**
     * Fetch all branch offices (Sedes) from the UNITEPC Central Gateway.
     */
    @Cacheable(value = "gateway-branch-offices")
    public List<BranchOfficeDto> getBranchOffices() {
        String token = getToken();
        try {
            List<BranchOfficeDto> result = this.restClient.get()
                    .uri("/api/v1/university/externals/research/branchOffices")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                    .header("clientId", this.requestClientId)
                    .header("X-Client-Id", this.requestClientId)
                    .retrieve()
                    .body(new ParameterizedTypeReference<List<BranchOfficeDto>>() {});
            return result != null ? result : Collections.emptyList();
        } catch (Exception ex) {
            log.warn("Error fetching branch offices from gateway: {}", ex.getMessage());
            throw new RuntimeException("Gateway branch offices request failed", ex);
        }
    }

    /**
     * Fetch careers filtered by branch office code.
     */
    @Cacheable(value = "gateway-careers", key = "#branchOfficeCode != null ? #branchOfficeCode : 'CBA'")
    public List<CareerDto> getCareers(String branchOfficeCode) {
        String token = getToken();
        try {
            List<CareerDto> result = this.restClient.get()
                    .uri(uriBuilder -> {
                        uriBuilder.path("/api/v1/university/externals/research/careers");
                        if (branchOfficeCode != null && !branchOfficeCode.isBlank()) {
                            uriBuilder.queryParam("branchOfficeCode", branchOfficeCode);
                        } else {
                            uriBuilder.queryParam("branchOfficeCode", "CBA");
                        }
                        return uriBuilder.build();
                    })
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                    .header("clientId", this.requestClientId)
                    .header("X-Client-Id", this.requestClientId)
                    .retrieve()
                    .body(new ParameterizedTypeReference<List<CareerDto>>() {});
            return result != null ? result : Collections.emptyList();
        } catch (Exception ex) {
            log.warn("Error fetching careers for branch office {}: {}", branchOfficeCode, ex.getMessage());
            throw new RuntimeException("Gateway careers request failed", ex);
        }
    }

    /**
     * Resolves a SEA branchOfficeId UUID to its branchOfficeCode (e.g. CBA, LPZ, STC).
     */
    public String resolveBranchOfficeCodeById(String branchOfficeId) {
        if (branchOfficeId == null || branchOfficeId.isBlank()) {
            return "CBA";
        }
        String target = branchOfficeId.trim();
        try {
            for (BranchOfficeDto bo : getBranchOffices()) {
                if (bo != null && target.equalsIgnoreCase(bo.id()) && bo.code() != null && !bo.code().isBlank()) {
                    return normalizeBranchOfficeCode(bo.code());
                }
            }
        } catch (Exception ex) {
            log.debug("Fallback branch office resolution for {}: {}", target, ex.getMessage());
        }
        return switch (target.toLowerCase()) {
            case "035656e1-140b-4221-aa8d-84541d4e6608" -> "LPZ";
            case "ccd014b4-3ad5-4385-b281-27f711562d38" -> "EAL";
            case "f355b875-7c6b-4bed-95d8-b3aa4651b6ab" -> "CBJ";
            case "bd45cf85-6dbc-4f1a-b8d6-e32188e524b5" -> "IVI";
            case "303e75e6-74c3-40b6-adad-ecea9a1a778f" -> "STC";
            case "e1498385-a339-4645-b580-0e09007dc7ed" -> "CVI";
            case "279bf4e7-f87b-44f2-a221-548cec0d6a8d" -> "GUA";
            case "fe4054d0-4594-4453-9efc-4fb9cd5824ef" -> "PTO";
            default -> "CBA";
        };
    }

    private static String normalizeBranchOfficeCode(String raw) {
        if (raw == null || raw.isBlank()) {
            return "CBA";
        }
        String upper = raw.trim().toUpperCase();
        if ("CBB".equals(upper) || "CBBA".equals(upper) || "COCHABAMBA".equals(upper)) {
            return "CBA";
        }
        return upper;
    }

    private static boolean isUuid(String value) {
        return value != null && value.trim().matches("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$");
    }

    /**
     * Fetch courses filtered by branch office code and career code or UUID.
     * SEA Gateway /courses strictly expects `careerId` (UUID) alongside `branchOfficeCode`.
     */
    @Cacheable(value = "gateway-courses", key = "(#branchOfficeCode != null ? #branchOfficeCode : 'CBA') + '_' + (#careerCode != null ? #careerCode : '')")
    public List<CourseDto> getCourses(String branchOfficeCode, String careerCode) {
        if (careerCode == null || careerCode.isBlank()) {
            return Collections.emptyList();
        }
        String effectiveBranch = normalizeBranchOfficeCode(branchOfficeCode);
        String cleanCareer = careerCode.trim();
        String resolvedCareerId = null;
        String resolvedCareerCode = isUuid(cleanCareer) ? null : cleanCareer.toUpperCase();

        if (isUuid(cleanCareer)) {
            resolvedCareerId = cleanCareer;
        } else {
            try {
                List<CareerDto> careers = getCareers(effectiveBranch);
                String targetNoCar = resolvedCareerCode.startsWith("CAR") && resolvedCareerCode.length() > 3
                        ? resolvedCareerCode.substring(3)
                        : resolvedCareerCode;
                String targetWithCar = resolvedCareerCode.startsWith("CAR")
                        ? resolvedCareerCode
                        : "CAR" + resolvedCareerCode;
                for (CareerDto c : careers) {
                    if (c == null || c.id() == null || c.code() == null) continue;
                    String cc = c.code().trim().toUpperCase();
                    if (cc.equals(resolvedCareerCode) || cc.equals(targetWithCar) || cc.equals(targetNoCar)) {
                        resolvedCareerId = c.id();
                        resolvedCareerCode = cc;
                        break;
                    }
                }
            } catch (Exception ex) {
                log.warn("Could not resolve careerId for {}/{}: {}", effectiveBranch, cleanCareer, ex.getMessage());
            }
        }

        if (resolvedCareerId == null || resolvedCareerId.isBlank()) {
            return Collections.emptyList();
        }

        final String finalCareerId = resolvedCareerId;
        final String finalCareerCode = resolvedCareerCode;
        String token = getToken();
        try {
            List<CourseDto> result = this.restClient.get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/api/v1/university/externals/research/courses")
                            .queryParam("branchOfficeCode", effectiveBranch)
                            .queryParam("careerId", finalCareerId)
                            .build())
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                    .header("clientId", this.requestClientId)
                    .header("X-Client-Id", this.requestClientId)
                    .retrieve()
                    .body(new ParameterizedTypeReference<List<CourseDto>>() {});
            if (result == null || result.isEmpty()) {
                return Collections.emptyList();
            }
            if (finalCareerCode == null) {
                return result;
            }
            return result.stream()
                    .map(c -> (c.careerCode() != null && !c.careerCode().isBlank())
                            ? c
                            : new CourseDto(
                                    c.id(),
                                    c.code(),
                                    c.name(),
                                    c.semester(),
                                    c.syllabusCourseId(),
                                    finalCareerCode,
                                    c.credits(),
                                    c.theoryHours(),
                                    c.practiceHours(),
                                    c.planCurricular()))
                    .toList();
        } catch (Exception ex) {
            log.warn("Error fetching courses for branch {} / career {} ({}): {}", effectiveBranch, cleanCareer, finalCareerId, ex.getMessage());
            return Collections.emptyList();
        }
    }

    /**
     * Fetch groups filtered by term, branchOfficeId, careerId, syllabusCourseId.
     */
    @Cacheable(value = "gateway-groups", key = "(#term != null ? #term : '2-2026') + '_' + (#branchOfficeId != null ? #branchOfficeId : '') + '_' + (#careerId != null ? #careerId : '') + '_' + (#syllabusCourseId != null ? #syllabusCourseId : '')")
    public List<GroupItemDto> getGroups(String term, String branchOfficeId, String careerId, String syllabusCourseId) {
        String token = getToken();
        try {
            List<GroupItemDto> result = this.restClient.get()
                    .uri(uriBuilder -> {
                        uriBuilder.path("/api/v1/student/externals/research/groups");
                        if (term != null && !term.isBlank()) {
                            uriBuilder.queryParam("term", term);
                        } else {
                            uriBuilder.queryParam("term", "2-2026");
                        }
                        if (branchOfficeId != null && !branchOfficeId.isBlank()) {
                            uriBuilder.queryParam("branchOfficeId", branchOfficeId);
                        }
                        if (careerId != null && !careerId.isBlank()) {
                            uriBuilder.queryParam("careerId", careerId);
                        }
                        if (syllabusCourseId != null && !syllabusCourseId.isBlank()) {
                            uriBuilder.queryParam("syllabusCourseId", syllabusCourseId);
                        }
                        return uriBuilder.build();
                    })
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                    .header("clientId", this.requestClientId)
                    .header("X-Client-Id", this.requestClientId)
                    .retrieve()
                    .body(new ParameterizedTypeReference<List<GroupItemDto>>() {});
            return result != null ? result : Collections.emptyList();
        } catch (Exception ex) {
            log.warn("Error fetching groups from gateway: {}", ex.getMessage());
            throw new RuntimeException("Gateway groups request failed", ex);
        }
    }

    /**
     * Fetch enrolled students by group ID.
     */
    public List<StudentItemDto> getStudentsByGroup(String groupId) {
        String token = getToken();
        try {
            List<StudentItemDto> result = this.restClient.get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/api/v1/student/externals/research/students/byGroup")
                            .queryParam("groupId", groupId)
                            .build())
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                    .header("clientId", this.requestClientId)
                    .header("X-Client-Id", this.requestClientId)
                    .retrieve()
                    .body(new ParameterizedTypeReference<List<StudentItemDto>>() {});
            return result != null ? result : Collections.emptyList();
        } catch (Exception ex) {
            log.warn("Error fetching students for group {}: {}", groupId, ex.getMessage());
            throw new RuntimeException("Gateway students request failed", ex);
        }
    }

    /**
     * Fetch campuses filtered by branch office ID.
     */
    public List<CampusDto> getCampuses(String branchOfficeId) {
        String token = getToken();
        try {
            List<CampusDto> result = this.restClient.get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/api/v1/student/externals/research/campuses")
                            .queryParam("branchOfficeId", branchOfficeId != null ? branchOfficeId : "")
                            .build())
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                    .header("clientId", this.requestClientId)
                    .header("X-Client-Id", this.requestClientId)
                    .retrieve()
                    .body(new ParameterizedTypeReference<List<CampusDto>>() {});
            return result != null ? result : Collections.emptyList();
        } catch (Exception ex) {
            log.warn("Error fetching campuses for branch office ID {}: {}", branchOfficeId, ex.getMessage());
            throw new RuntimeException("Gateway campuses request failed", ex);
        }
    }

    /**
     * Fetch all academic timeframes from UNITEPC Gateway.
     */
    public List<TimeFrameDto> getTimeFrames() {
        String token = getToken();
        try {
            List<TimeFrameDto> result = this.restClient.get()
                    .uri("/api/v1/university/externals/research/timeFrames")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                    .header("clientId", this.requestClientId)
                    .header("X-Client-Id", this.requestClientId)
                    .retrieve()
                    .body(new ParameterizedTypeReference<List<TimeFrameDto>>() {});
            return result != null ? result : Collections.emptyList();
        } catch (Exception ex) {
            log.warn("Error fetching all timeframes: {}", ex.getMessage());
            throw new RuntimeException("Gateway timeframes request failed", ex);
        }
    }

    /**
     * Fetch active institutional academic timeframe.
     */
    public TimeFrameDto getActiveTimeFrame() {
        String token = getToken();
        try {
            return this.restClient.get()
                    .uri("/api/v1/university/externals/research/timeFrames/active")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                    .header("clientId", this.requestClientId)
                    .header("X-Client-Id", this.requestClientId)
                    .retrieve()
                    .body(TimeFrameDto.class);
        } catch (Exception ex) {
            log.warn("Error fetching active timeframe: {}", ex.getMessage());
            throw new RuntimeException("Gateway active timeframe request failed", ex);
        }
    }

    /**
     * Fetch academic timeframes by career and branch office.
     */
    public List<TimeFrameDto> getTimeFrameCareers(String branchOfficeCode, String careerCode) {
        String token = getToken();
        try {
            List<TimeFrameDto> result = this.restClient.get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/api/v1/university/externals/research/timeFrameCareers")
                            .queryParam("branchOfficeCode", branchOfficeCode != null && !branchOfficeCode.isBlank() ? branchOfficeCode : "CBA")
                            .queryParam("careerCode", careerCode != null && !careerCode.isBlank() ? careerCode : "CARCCP")
                            .build())
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                    .header("clientId", this.requestClientId)
                    .header("X-Client-Id", this.requestClientId)
                    .retrieve()
                    .body(new ParameterizedTypeReference<List<TimeFrameDto>>() {});
            return result != null ? result : Collections.emptyList();
        } catch (Exception ex) {
            log.warn("Error fetching timeFrameCareers for branch {} / career {}: {}", branchOfficeCode, careerCode, ex.getMessage());
            throw new RuntimeException("Gateway timeFrameCareers request failed", ex);
        }
    }

    /**
     * Fetch active academic timeframe for a specific career and branch office.
     */
    public TimeFrameDto getActiveTimeFrameCareer(String branchOfficeCode, String careerCode) {
        String token = getToken();
        try {
            return this.restClient.get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/api/v1/university/externals/research/timeFrameCareers/active")
                            .queryParam("branchOfficeCode", branchOfficeCode != null && !branchOfficeCode.isBlank() ? branchOfficeCode : "CBA")
                            .queryParam("careerCode", careerCode != null && !careerCode.isBlank() ? careerCode : "CARCCP")
                            .build())
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                    .header("clientId", this.requestClientId)
                    .header("X-Client-Id", this.requestClientId)
                    .retrieve()
                    .body(TimeFrameDto.class);
        } catch (Exception ex) {
            log.warn("Error fetching active timeFrameCareer for branch {} / career {}: {}", branchOfficeCode, careerCode, ex.getMessage());
            throw new RuntimeException("Gateway active timeFrameCareer request failed", ex);
        }
    }

    /**
     * Fetch analytical program from UNITEPC Gateway (currently on hold on gateway side).
     * Returns empty Optional if on hold or if server responds with error/empty body.
     */
    public java.util.Optional<Map<String, Object>> getAnalyticalProgram(String courseCode, String branchOfficeCode, String careerCode) {
        try {
            String token = getToken();
            Map<String, Object> result = this.restClient.get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/api/v1/university/externals/research/analyticalProgram")
                            .queryParam("courseCode", courseCode)
                            .queryParam("branchOfficeCode", branchOfficeCode != null && !branchOfficeCode.isBlank() ? branchOfficeCode : "CBA")
                            .queryParam("careerCode", careerCode != null && !careerCode.isBlank() ? careerCode : "CARCCP")
                            .build())
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                    .header("clientId", this.requestClientId)
                    .header("X-Client-Id", this.requestClientId)
                    .retrieve()
                    .body(new ParameterizedTypeReference<Map<String, Object>>() {});
            return java.util.Optional.ofNullable(result);
        } catch (Exception ex) {
            log.info("Analytical program endpoint on hold or returned error for course {}: {}", courseCode, ex.getMessage());
            return java.util.Optional.empty();
        }
    }

    /**
     * Test gateway connectivity and token retrieval.
     */
    public boolean isOnline() {
        try {
            String token = getToken();
            return token != null && !token.isBlank();
        } catch (Exception e) {
            return false;
        }
    }

    public Instant getTokenExpiresAt() {
        return this.tokenExpiresAt;
    }

    public void setCachedTokenForTesting(String token, Instant expiresAt) {
        synchronized (this.tokenLock) {
            this.cachedToken = token;
            this.tokenExpiresAt = expiresAt;
        }
    }
}
