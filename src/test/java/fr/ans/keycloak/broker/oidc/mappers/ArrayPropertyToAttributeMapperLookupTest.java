package fr.ans.keycloak.broker.oidc.mappers;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.keycloak.broker.oidc.OIDCIdentityProvider;
import org.keycloak.broker.oidc.mappers.AbstractClaimMapper;
import org.keycloak.broker.oidc.mappers.AbstractJsonUserAttributeMapper;
import org.keycloak.broker.provider.BrokeredIdentityContext;
import org.keycloak.models.IdentityProviderMapperModel;
import org.keycloak.models.IdentityProviderModel;
import org.keycloak.representations.JsonWebToken;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * Lecture du claim depuis le contexte Keycloak (jetons, puis userinfo).
 * <p>
 * Le dernier recours de {@code AbstractClaimMapper.getClaimValue(BrokeredIdentityContext, String)} est
 * {@code AbstractJsonUserAttributeMapper.getJsonValue} sur le userinfo, qui journalise chaque objet d'une
 * liste (WARN) et le userinfo entier (DEBUG). Hors mode historique, le mapper ne doit jamais l'appeler.
 * {@code getJsonValue} écrit toujours une ligne DEBUG en entrée : un journal vide sur sa catégorie, au
 * niveau ALL, prouve qu'il n'a pas été appelé (le test du mode historique vérifie que la capture marche).
 */
class ArrayPropertyToAttributeMapperLookupTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String CLAIM = "SubjectRefPro.exercices";
    private static final String HUB = "activities.numeroFinessSite##activities.numeroFinessetablissementJuridique";
    private static final List<String> DOCTOR_FINESS = List.of("990000011", "990000021", "990000032", "990000043",
            "990000054", "990000010", "990000050");

    /** Gardé en champ : java.util.logging ne retient ses loggers que par référence faible. */
    private Logger keycloakLookupLogger;
    private Level previousLevel;
    private final List<LogRecord> records = new ArrayList<>();
    private final Handler capture = new Handler() {
        @Override
        public void publish(LogRecord record) {
            records.add(record);
        }

        @Override
        public void flush() {
        }

        @Override
        public void close() {
        }
    };

    @BeforeEach
    void captureKeycloakLookupLog() {
        keycloakLookupLogger = Logger.getLogger(AbstractJsonUserAttributeMapper.class.getName());
        previousLevel = keycloakLookupLogger.getLevel();
        keycloakLookupLogger.setLevel(Level.ALL);
        capture.setLevel(Level.ALL);
        keycloakLookupLogger.addHandler(capture);
    }

    @AfterEach
    void releaseKeycloakLookupLog() {
        keycloakLookupLogger.removeHandler(capture);
        keycloakLookupLogger.setLevel(previousLevel);
    }

    private static JsonNode fixture(String name) throws IOException {
        try (InputStream in = ArrayPropertyToAttributeMapperLookupTest.class.getResourceAsStream("/psc/" + name)) {
            return MAPPER.readTree(in);
        }
    }

    private static IdentityProviderMapperModel mapper(String claim, String jsonProperty) {
        IdentityProviderMapperModel model = new IdentityProviderMapperModel();
        Map<String, String> config = new HashMap<>();
        config.put(AbstractClaimMapper.CLAIM, claim);
        config.put(ArrayPropertyToAttributeMapper.JSON_PROPERTY, jsonProperty);
        config.put(ArrayPropertyToAttributeMapper.USER_ATTRIBUTE, "psc_finess");
        model.setConfig(config);
        return model;
    }

    private static BrokeredIdentityContext context(JsonNode userInfo) {
        BrokeredIdentityContext context = new BrokeredIdentityContext("subject", new IdentityProviderModel());
        if (userInfo != null) {
            context.getContextData().put(OIDCIdentityProvider.USER_INFO, userInfo);
        }
        return context;
    }

    /** Un jeton dont le claim SubjectRefPro porte un seul FINESS de site. */
    private static JsonWebToken tokenWithSite(String finess) {
        JsonWebToken token = new JsonWebToken();
        token.setOtherClaims("SubjectRefPro", Map.of("exercices", List.of(
                Map.of("activities", List.of(Map.of("numeroFinessSite", finess))))));
        return token;
    }

    @Test
    void nestedConfigurationNeverCallsKeycloakUserInfoLookup() throws IOException {
        List<String> values = ArrayPropertyToAttributeMapper.extractValues(
                mapper(CLAIM, HUB), context(fixture("doctor-five-activities.json")));

        assertEquals(DOCTOR_FINESS, values);
        assertEquals(List.of(), messages());
    }

    @Test
    void singleDottedPropertyNeverCallsKeycloakUserInfoLookup() throws IOException {
        List<String> values = ArrayPropertyToAttributeMapper.extractValues(
                mapper(CLAIM, "activities.numeroFinessSite"), context(fixture("doctor-five-activities.json")));

        assertEquals(List.of("990000011", "990000021", "990000032", "990000043", "990000054"), values);
        assertEquals(List.of(), messages());
    }

    @Test
    void legacyConfigurationStillUsesKeycloakLookup() throws IOException {
        JsonNode userInfo = MAPPER.readTree("{\"roles\":[{\"id\":\"a\"},{\"id\":\"b\"}]}");

        List<String> values = ArrayPropertyToAttributeMapper.extractValues(mapper("roles", "id"), context(userInfo));

        assertEquals(List.of("a", "b"), values);
        assertFalse(records.isEmpty(), "the log capture must see Keycloak's userinfo lookup in legacy mode");
    }

    @Test
    void nestedConfigurationReadsTheAccessTokenFirst() throws IOException {
        BrokeredIdentityContext context = context(fixture("doctor-five-activities.json"));
        context.getContextData().put(OIDCIdentityProvider.VALIDATED_ACCESS_TOKEN, tokenWithSite("990000099"));
        context.getContextData().put(OIDCIdentityProvider.VALIDATED_ID_TOKEN, tokenWithSite("990000088"));

        assertEquals(List.of("990000099"), ArrayPropertyToAttributeMapper.extractValues(mapper(CLAIM, HUB), context));
        assertEquals(List.of(), messages());
    }

    @Test
    void nestedConfigurationReadsTheIdTokenWhenTheAccessTokenLacksTheClaim() throws IOException {
        BrokeredIdentityContext context = context(fixture("doctor-five-activities.json"));
        context.getContextData().put(OIDCIdentityProvider.VALIDATED_ACCESS_TOKEN, new JsonWebToken());
        context.getContextData().put(OIDCIdentityProvider.VALIDATED_ID_TOKEN, tokenWithSite("990000088"));

        assertEquals(List.of("990000088"), ArrayPropertyToAttributeMapper.extractValues(mapper(CLAIM, HUB), context));
        assertEquals(List.of(), messages());
    }

    @Test
    void nestedConfigurationReadsTheUserInfoWhenTheTokensLackTheClaim() throws IOException {
        BrokeredIdentityContext context = context(fixture("doctor-five-activities.json"));
        context.getContextData().put(OIDCIdentityProvider.VALIDATED_ACCESS_TOKEN, new JsonWebToken());
        context.getContextData().put(OIDCIdentityProvider.VALIDATED_ID_TOKEN, new JsonWebToken());

        assertEquals(DOCTOR_FINESS, ArrayPropertyToAttributeMapper.extractValues(mapper(CLAIM, HUB), context));
        assertEquals(List.of(), messages());
    }

    @Test
    void unreadableIdTokenTextFallsBackToTheUserInfo() throws IOException {
        BrokeredIdentityContext context = context(fixture("doctor-five-activities.json"));
        context.getContextData().put(OIDCIdentityProvider.VALIDATED_ID_TOKEN, "not-a-jwt");

        assertEquals(DOCTOR_FINESS, ArrayPropertyToAttributeMapper.extractValues(mapper(CLAIM, HUB), context));
        assertEquals(List.of(), messages());
    }

    @Test
    void nestedConfigurationWithoutClaimGivesEmpty() throws IOException {
        BrokeredIdentityContext context = context(fixture("doctor-five-activities.json"));
        context.getContextData().put(OIDCIdentityProvider.VALIDATED_ACCESS_TOKEN, tokenWithSite("990000099"));

        assertEquals(List.of(), ArrayPropertyToAttributeMapper.extractValues(mapper(null, HUB), context));
        assertEquals(List.of(), messages());
    }

    /** Niveau et début de chaque message capturé (assez pour reconnaître la fuite sans tout l'afficher). */
    private List<String> messages() {
        return records.stream()
                .map(r -> r.getLevel() + " " + r.getMessage().substring(0, Math.min(60, r.getMessage().length())))
                .toList();
    }
}
