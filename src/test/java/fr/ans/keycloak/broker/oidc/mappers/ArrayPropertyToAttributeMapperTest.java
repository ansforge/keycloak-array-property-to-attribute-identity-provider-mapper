package fr.ans.keycloak.broker.oidc.mappers;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ArrayPropertyToAttributeMapperTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String CLAIM = "SubjectRefPro.exercices";
    private static final List<String> HUB = List.of(
            "activities.numeroFinessSite", "activities.numeroFinessetablissementJuridique");

    private static JsonNode fixture(String name) throws IOException {
        try (InputStream in = ArrayPropertyToAttributeMapperTest.class.getResourceAsStream("/psc/" + name)) {
            return MAPPER.readTree(in);
        }
    }

    @Test
    void pscHubConfigReadsEverySiteThenLegalEntity() throws IOException {
        List<String> values = ArrayPropertyToAttributeMapper.extractValues(
                null, fixture("doctor-five-activities.json"), CLAIM, HUB);
        assertEquals(List.of("990000011", "990000021", "990000032", "990000043", "990000054",
                "990000010", "990000050"), values);
    }

    @Test
    void siteEqualToLegalEntityStoredOnce() throws IOException {
        List<String> values = ArrayPropertyToAttributeMapper.extractValues(
                null, fixture("doctor-five-activities.json"), CLAIM, HUB);
        assertEquals(1, values.stream().filter("990000032"::equals).count());
    }

    @Test
    void subjectRefProAsJsonString() throws IOException {
        JsonNode doctor = fixture("doctor-five-activities.json");
        ObjectNode asString = MAPPER.createObjectNode();
        asString.put("SubjectRefPro", doctor.get("SubjectRefPro").toString());
        List<String> expected = List.of("990000011", "990000021", "990000032", "990000043", "990000054",
                "990000010", "990000050");
        assertEquals(expected, ArrayPropertyToAttributeMapper.extractValues(null, doctor, CLAIM, HUB));
        assertEquals(expected, ArrayPropertyToAttributeMapper.extractValues(null, asString, CLAIM, HUB));
    }

    @Test
    void numberFinessBecomesText() throws IOException {
        JsonNode userInfo = MAPPER.readTree(
                "{\"SubjectRefPro\":{\"exercices\":[{\"activities\":[{\"numeroFinessSite\":630999035}]}]}}");
        assertEquals(List.of("630999035"),
                ArrayPropertyToAttributeMapper.extractValues(null, userInfo, CLAIM, HUB));
    }

    @Test
    void noExercicesGivesEmpty() throws IOException {
        JsonNode userInfo = MAPPER.readTree("{\"SubjectRefPro\":{\"codeCivilite\":\"M\"}}");
        assertEquals(List.of(), ArrayPropertyToAttributeMapper.extractValues(null, userInfo, CLAIM, HUB));
    }

    @Test
    void noActivitiesGivesEmpty() throws IOException {
        JsonNode userInfo = MAPPER.readTree("{\"SubjectRefPro\":{\"exercices\":[{\"codeProfession\":\"10\"}]}}");
        assertEquals(List.of(), ArrayPropertyToAttributeMapper.extractValues(null, userInfo, CLAIM, HUB));
    }

    @Test
    void legacySingleLevelUnchanged() {
        Object standard = List.of(
                Map.of("id", "a"), Map.of("id", ""), Map.of("id", "a"), Map.of("id", Map.of("x", 1)));
        assertEquals(List.of("a", "", "a", "{\"x\":1}"),
                ArrayPropertyToAttributeMapper.extractValues(standard, null, "roles", List.of("id")));
    }

    @Test
    void legacyFallsBackToUserInfoWhenStandardIsNull() throws IOException {
        JsonNode userInfo = MAPPER.readTree("{\"roles\":[{\"id\":\"a\"},{\"id\":\"\"},{\"id\":\"a\"},{\"id\":\"b\"}]}");
        assertEquals(List.of("a", "b"),
                ArrayPropertyToAttributeMapper.extractValues(null, userInfo, "roles", List.of("id")));
    }

    @Test
    void splitPropertiesTrimsAndDropsBlanks() {
        assertEquals(List.of("a.b", "c"), ArrayPropertyToAttributeMapper.splitProperties(" a.b ## ##c"));
        assertEquals(List.of("name"), ArrayPropertyToAttributeMapper.splitProperties("name"));
    }

    @Test
    void valuesAreTrimmedAndDeduplicated() throws IOException {
        JsonNode userInfo = MAPPER.readTree("{\"SubjectRefPro\":{\"exercices\":[{\"activities\":["
                + "{\"numeroFinessSite\":\" 990000011 \",\"numeroFinessetablissementJuridique\":\"990000011\"}]}]}}");
        assertEquals(List.of("990000011"),
                ArrayPropertyToAttributeMapper.extractValues(null, userInfo, CLAIM, HUB));
    }

    @Test
    void emptyActivitiesListGivesEmpty() throws IOException {
        JsonNode userInfo = MAPPER.readTree("{\"SubjectRefPro\":{\"exercices\":[{\"activities\":[]}]}}");
        assertEquals(List.of(), ArrayPropertyToAttributeMapper.extractValues(null, userInfo, CLAIM, HUB));
    }

    @Test
    void invalidJsonStringGivesEmpty() throws IOException {
        JsonNode userInfo = MAPPER.readTree("{\"SubjectRefPro\":\"{oops\"}");
        assertEquals(List.of(), ArrayPropertyToAttributeMapper.extractValues(null, userInfo, CLAIM, HUB));
    }

    @Test
    void nullUserInfoAndNullStandardGivesEmpty() {
        assertEquals(List.of(), ArrayPropertyToAttributeMapper.extractValues(null, null, CLAIM, HUB));
    }

    @Test
    void standardValueOnNewRulesPath() {
        Object standard = List.of(
                Map.of("activities", List.of(
                        Map.of("numeroFinessSite", "990000011", "numeroFinessetablissementJuridique", "990000010"),
                        Map.of("numeroFinessSite", "990000021", "numeroFinessetablissementJuridique", ""))));
        assertEquals(List.of("990000011", "990000021", "990000010"),
                ArrayPropertyToAttributeMapper.extractValues(standard, null, CLAIM, HUB));
    }
}
