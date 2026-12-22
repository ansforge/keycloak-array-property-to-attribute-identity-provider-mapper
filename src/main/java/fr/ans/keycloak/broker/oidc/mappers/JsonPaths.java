package fr.ans.keycloak.broker.oidc.mappers;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.List;

/**
 * Walks a dotted path through a JSON document, entering every array element by element.
 */
final class JsonPaths {

    private JsonPaths() {
    }

    /**
     * Collects the values found at {@code dottedPath} below {@code root}, in document order.
     * <p>
     * The path is split on {@code .}. At each step an array is entered element by element, so
     * {@code exercices.activities.numeroFinessSite} visits every activity of every exercise.
     * A missing or null field yields nothing. When the node reached at the last step is itself
     * an array, its elements are returned (one level), not the array node.
     *
     * @return the leaves, never {@code null}; empty if {@code root} is null or {@code dottedPath} is blank
     */
    static List<JsonNode> walk(JsonNode root, String dottedPath) {
        List<JsonNode> result = new ArrayList<>();
        if (root == null || dottedPath == null || dottedPath.isBlank()) {
            return result;
        }
        collect(root, dottedPath.split("\\.", -1), 0, result);
        return result;
    }

    private static void collect(JsonNode node, String[] steps, int index, List<JsonNode> out) {
        if (node == null || node.isNull() || node.isMissingNode()) {
            return;
        }
        if (index == steps.length) {
            if (node.isArray()) {
                for (JsonNode element : node) {
                    if (!element.isNull()) {
                        out.add(element);
                    }
                }
            } else {
                out.add(node);
            }
            return;
        }
        if (node.isArray()) {
            for (JsonNode element : node) {
                collect(element, steps, index, out);
            }
            return;
        }
        collect(node.get(steps[index]), steps, index + 1, out);
    }
}
