package fr.ans.keycloak.broker.oidc.mappers;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JsonPathsTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static JsonNode json(String text) throws IOException {
        return MAPPER.readTree(text);
    }

    private static JsonNode fixture(String name) throws IOException {
        try (InputStream in = JsonPathsTest.class.getResourceAsStream("/psc/" + name)) {
            return MAPPER.readTree(in);
        }
    }

    private static List<String> texts(List<JsonNode> nodes) {
        return nodes.stream().map(JsonNode::asText).toList();
    }

    @Test
    void walksListOfObjects() throws IOException {
        JsonNode root = json("[{\"a\":1},{\"a\":2}]");
        assertEquals(List.of("1", "2"), texts(JsonPaths.walk(root, "a")));
    }

    @Test
    void walksNestedLists() throws IOException {
        JsonNode root = fixture("doctor-five-activities.json");
        List<JsonNode> sites = JsonPaths.walk(root, "SubjectRefPro.exercices.activities.numeroFinessSite");
        assertEquals(
                List.of("990000011", "990000021", "990000032", "990000043", "990000054"),
                texts(sites));
    }

    @Test
    void walksLegalEntityNumbersKeepingBlanks() throws IOException {
        JsonNode root = fixture("doctor-five-activities.json");
        List<JsonNode> legal = JsonPaths.walk(root, "SubjectRefPro.exercices.activities.numeroFinessetablissementJuridique");
        assertEquals(List.of("990000010", "", "990000032", "", "990000050"), texts(legal));
    }

    @Test
    void twoExercisesFlattened() throws IOException {
        JsonNode root = fixture("nurse-two-exercises.json");
        List<JsonNode> sites = JsonPaths.walk(root, "SubjectRefPro.exercices.activities.numeroFinessSite");
        assertEquals(List.of("990000065", "990000076"), texts(sites));
    }

    @Test
    void missingFieldYieldsNothing() throws IOException {
        JsonNode root = json("{\"SubjectRefPro\":{\"exercices\":[{\"codeProfession\":\"10\"}]}}");
        assertTrue(JsonPaths.walk(root, "SubjectRefPro.exercices.activities.numeroFinessSite").isEmpty());
    }

    @Test
    void nullFieldYieldsNothing() throws IOException {
        JsonNode root = json("{\"a\":{\"b\":null}}");
        assertTrue(JsonPaths.walk(root, "a.b").isEmpty());
    }

    @Test
    void emptyListYieldsNothing() throws IOException {
        JsonNode root = json("{\"exercices\":[]}");
        assertTrue(JsonPaths.walk(root, "exercices.activities").isEmpty());
        assertTrue(JsonPaths.walk(root, "exercices").isEmpty());
    }

    @Test
    void arrayLeafIsFlattenedOneLevel() throws IOException {
        JsonNode root = json("{\"a\":[{\"b\":[\"x\",\"y\"]},{\"b\":[\"z\"]}]}");
        assertEquals(List.of("x", "y", "z"), texts(JsonPaths.walk(root, "a.b")));
    }

    @Test
    void scalarLeafIsReturnedAsIs() throws IOException {
        JsonNode root = json("{\"a\":{\"b\":\"v\"}}");
        assertEquals(List.of("v"), texts(JsonPaths.walk(root, "a.b")));
    }

    @Test
    void nullRootOrBlankPath() throws IOException {
        assertTrue(JsonPaths.walk(null, "a").isEmpty());
        assertTrue(JsonPaths.walk(json("{\"a\":1}"), null).isEmpty());
        assertTrue(JsonPaths.walk(json("{\"a\":1}"), "").isEmpty());
        assertTrue(JsonPaths.walk(json("{\"a\":1}"), "   ").isEmpty());
    }
}
