package fr.ans.keycloak.broker.oidc.mappers;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.keycloak.broker.oidc.OIDCIdentityProvider;
import org.keycloak.broker.oidc.mappers.AbstractClaimMapper;
import org.keycloak.broker.oidc.KeycloakOIDCIdentityProviderFactory;
import org.keycloak.broker.oidc.OIDCIdentityProviderFactory;
import org.keycloak.broker.provider.BrokeredIdentityContext;
import org.keycloak.broker.provider.IdentityProviderMapper;
import org.keycloak.jose.jws.JWSInput;
import org.keycloak.jose.jws.JWSInputException;
import org.keycloak.models.IdentityProviderMapperModel;
import org.keycloak.models.IdentityProviderSyncMode;
import org.keycloak.models.KeycloakSession;
import org.keycloak.models.RealmModel;
import org.keycloak.models.UserModel;
import org.keycloak.provider.ProviderConfigProperty;
import org.keycloak.representations.JsonWebToken;

import java.util.*;

/**
 * Mapper IdP OIDC personnalisé.
 * Prend un claim qui est un tableau d'objets JSON (ex: "roles":[{"id":1,"name":"admin"},...])
 * et alimente un attribut utilisateur multivalué avec les valeurs d'une propriété donnée
 * de chaque objet (ex: "roleNames": ["admin", "editor"]).
 */
public class ArrayPropertyToAttributeMapper extends AbstractClaimMapper implements IdentityProviderMapper {

    public static final String PROVIDER_ID = "array-property-to-attribute-mapper";

    public static final String JSON_PROPERTY = "jsonProperty";
    public static final String USER_ATTRIBUTE = "user.attribute";

    public static final String[] COMPATIBLE_PROVIDERS = {
            KeycloakOIDCIdentityProviderFactory.PROVIDER_ID,
            OIDCIdentityProviderFactory.PROVIDER_ID
    };

    private static final List<ProviderConfigProperty> configProperties = new ArrayList<>();
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    static {
        ProviderConfigProperty claimProperty = new ProviderConfigProperty();
        claimProperty.setName(CLAIM); // "claim", hérité de AbstractClaimMapper
        claimProperty.setLabel("Claim (tableau d'objets)");
        claimProperty.setHelpText(
                "Nom du claim source. Doit être un tableau d'objets JSON, ex: 'roles'. " +
                "Notation pointée possible pour des claims imbriqués, ex: 'data.roles'.");
        claimProperty.setType(ProviderConfigProperty.STRING_TYPE);
        configProperties.add(claimProperty);

        ProviderConfigProperty jsonPropertyProperty = new ProviderConfigProperty();
        jsonPropertyProperty.setName(JSON_PROPERTY);
        jsonPropertyProperty.setLabel("Propriété à extraire");
        jsonPropertyProperty.setHelpText(
                "Propriété(s) à extraire de chaque objet du tableau, ex: 'name'. Notation pointée possible "
                + "pour descendre dans des listes imbriquées, ex: 'activities.numeroFinessSite' "
                + "(chaque liste rencontrée est parcourue élément par élément). "
                + "Plusieurs chemins possibles : ajouter une valeur par chemin ; leurs résultats sont réunis, "
                + "sans doublon. Seuls les textes, nombres et booléens sont retenus, rognés des espaces "
                + "(sauf mode historique : une seule propriété sans point, voir README).");
        jsonPropertyProperty.setType(ProviderConfigProperty.MULTIVALUED_STRING_TYPE);
        configProperties.add(jsonPropertyProperty);

        ProviderConfigProperty attributeProperty = new ProviderConfigProperty();
        attributeProperty.setName(USER_ATTRIBUTE);
        attributeProperty.setLabel("Attribut utilisateur cible");
        attributeProperty.setHelpText(
                "Nom de l'attribut utilisateur Keycloak à alimenter (sera multivalué), ex: 'roleNames'.");
        attributeProperty.setType(ProviderConfigProperty.STRING_TYPE);
        configProperties.add(attributeProperty);
    }

    @Override
    public boolean supportsSyncMode(IdentityProviderSyncMode syncMode) {
        return true;
    }

    @Override
    public String[] getCompatibleProviders() {
        return COMPATIBLE_PROVIDERS;
    }

    @Override
    public String getId() {
        return PROVIDER_ID;
    }

    @Override
    public String getDisplayCategory() {
        return "Attribute Importer";
    }

    @Override
    public String getDisplayType() {
        return "Array Property to Attribute Importer";
    }

    @Override
    public String getHelpText() {
        return "Extrait une propriété de chaque objet d'un claim de type tableau d'objets "
                + "et l'importe comme attribut utilisateur multivalué.";
    }

    @Override
    public List<ProviderConfigProperty> getConfigProperties() {
        return configProperties;
    }

    @Override
    public void preprocessFederatedIdentity(KeycloakSession session, RealmModel realm,
                                             IdentityProviderMapperModel mapperModel,
                                             BrokeredIdentityContext context) {
        List<String> values = extractValues(mapperModel, context);
        context.setUserAttribute(mapperModel.getConfig().get(USER_ATTRIBUTE), values);
    }

    @Override
    public void importNewUser(KeycloakSession session, RealmModel realm, UserModel user,
                               IdentityProviderMapperModel mapperModel,
                               BrokeredIdentityContext context) {
        setUserAttribute(user, mapperModel, context);
    }

    @Override
    public void updateBrokeredUser(KeycloakSession session, RealmModel realm, UserModel user,
                                    IdentityProviderMapperModel mapperModel,
                                    BrokeredIdentityContext context) {
        setUserAttribute(user, mapperModel, context);
    }

    private void setUserAttribute(UserModel user, IdentityProviderMapperModel mapperModel,
                                   BrokeredIdentityContext context) {
        String attributeName = mapperModel.getConfig().get(USER_ATTRIBUTE);
        if (attributeName == null || attributeName.trim().isEmpty()) {
            return;
        }
        List<String> values = extractValues(mapperModel, context);
        user.setAttribute(attributeName, values);
    }

    /**
     * Adaptateur Keycloak : rassemble les quatre arguments de {@link #extractValues(Object, JsonNode, String, List)}.
     * <p>
     * Mode historique (une seule propriété sans point) : le claim brut vient du mécanisme standard de Keycloak
     * ({@link AbstractClaimMapper#getClaimValue(IdentityProviderMapperModel, BrokeredIdentityContext)} : access
     * token, ID token, puis userinfo), comme dans la version 1.0.0.
     * <p>
     * Sinon : seuls les deux jetons validés sont lus par Keycloak ({@link #getTokenClaimValue}), puis le mapper
     * parcourt lui-même le userinfo. Le dernier recours de Keycloak,
     * {@code AbstractJsonUserAttributeMapper.getJsonValue}, n'est jamais appelé : il écrit dans le journal chaque
     * objet d'une liste (WARN), par exemple tout un exercice Pro Santé Connect, et le userinfo entier (DEBUG).
     */
    static List<String> extractValues(IdentityProviderMapperModel mapperModel,
                                      BrokeredIdentityContext context) {
        List<String> properties = splitProperties(mapperModel.getConfig().get(JSON_PROPERTY));
        if (properties.isEmpty()) {
            return new ArrayList<>();
        }
        String claimPath = mapperModel.getConfig().get(CLAIM);
        Object rawClaimValue = isLegacy(properties)
                ? getClaimValue(mapperModel, context)
                : getTokenClaimValue(context, claimPath);
        Object userInfo = context.getContextData().get(OIDCIdentityProvider.USER_INFO);
        JsonNode userInfoNode = userInfo instanceof JsonNode ? (JsonNode) userInfo : null;
        return extractValues(rawClaimValue, userInfoNode, claimPath, properties);
    }

    /**
     * Le claim lu dans l'access token validé, puis dans l'ID token validé, avec
     * {@link AbstractClaimMapper#getClaimValue(JsonWebToken, String)} : les deux premières étapes de
     * {@link AbstractClaimMapper#getClaimValue(BrokeredIdentityContext, String)}, sans la troisième (le userinfo).
     * Un ID token reçu sous forme de texte est décodé comme Keycloak le fait ; illisible, il est ignoré.
     *
     * @return la valeur trouvée, ou {@code null} (claim absent des deux jetons, ou chemin vide)
     */
    static Object getTokenClaimValue(BrokeredIdentityContext context, String claimPath) {
        if (claimPath == null || claimPath.isBlank()) {
            return null;
        }
        Map<String, Object> data = context.getContextData();
        Object accessToken = data.get(OIDCIdentityProvider.VALIDATED_ACCESS_TOKEN);
        if (accessToken instanceof JsonWebToken) {
            Object value = AbstractClaimMapper.getClaimValue((JsonWebToken) accessToken, claimPath);
            if (value != null) {
                return value;
            }
        }
        Object rawIdToken = data.get(OIDCIdentityProvider.VALIDATED_ID_TOKEN);
        JsonWebToken idToken = null;
        if (rawIdToken instanceof JsonWebToken) {
            idToken = (JsonWebToken) rawIdToken;
        } else if (rawIdToken instanceof String) {
            try {
                idToken = new JWSInput((String) rawIdToken).readJsonContent(JsonWebToken.class);
            } catch (JWSInputException e) {
                return null;
            }
        }
        return idToken == null ? null : AbstractClaimMapper.getClaimValue(idToken, claimPath);
    }

    /** Mode historique : une seule propriété, sans point. */
    private static boolean isLegacy(List<String> properties) {
        return properties.size() == 1 && !properties.get(0).contains(".");
    }

    /** Découpe la valeur stockée de jsonProperty sur "##", en retirant espaces et valeurs vides. */
    static List<String> splitProperties(String stored) {
        List<String> properties = new ArrayList<>();
        if (stored == null) {
            return properties;
        }
        for (String part : stored.split("##")) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty()) {
                properties.add(trimmed);
            }
        }
        return properties;
    }

    /**
     * Calcule les valeurs de l'attribut.
     * <p>
     * Mode historique : une seule propriété sans point ET valeur standard Keycloak non nulle. La boucle
     * est celle de la version 1.0.0 d'ANS, inchangée.
     * Sinon : chemins pointés, plusieurs propriétés ; la valeur des jetons si elle existe, sinon le claim
     * cherché dans le userinfo ; texte uniquement, rogné (nombres et booléens en texte), objets ignorés,
     * valeurs vides ignorées, doublons retirés.
     */
    static List<String> extractValues(Object standardClaimValue, JsonNode userInfo,
                                      String claimPath, List<String> properties) {
        if (properties == null || properties.isEmpty()) {
            return new ArrayList<>();
        }
        if (standardClaimValue != null && isLegacy(properties)) {
            return legacyExtract(standardClaimValue, properties.get(0));
        }

        List<JsonNode> claimNodes = new ArrayList<>();
        if (standardClaimValue != null) {
            claimNodes.add(parseIfJsonText(OBJECT_MAPPER.valueToTree(standardClaimValue)));
        } else if (claimPath != null && !claimPath.isBlank()) {
            claimNodes = resolveClaim(userInfo, claimPath);
        }

        Set<String> result = new LinkedHashSet<>();
        for (String property : properties) {
            for (JsonNode claimNode : claimNodes) {
                for (JsonNode leaf : JsonPaths.walk(claimNode, property)) {
                    if (leaf.isTextual() || leaf.isNumber() || leaf.isBoolean()) {
                        String text = leaf.asText().trim();
                        if (!text.isEmpty()) {
                            result.add(text);
                        }
                    }
                }
            }
        }
        return new ArrayList<>(result);
    }

    /** Boucle de la version 1.0.0 d'ANS, inchangée. */
    private static List<String> legacyExtract(Object rawClaimValue, String propertyName) {
        List<String> result = new ArrayList<>();

        // Normalise en JsonNode quel que soit le type renvoyé par Keycloak
        // (peut être List<Map>, JsonNode, tableau, etc. selon la provenance du claim)
        JsonNode arrayNode = OBJECT_MAPPER.valueToTree(rawClaimValue);

        if (arrayNode == null || !arrayNode.isArray()) {
            return result;
        }

        for (JsonNode element : arrayNode) {
            if (element == null || element.isNull()) {
                continue;
            }
            JsonNode propNode = element.get(propertyName);
            if (propNode != null && !propNode.isNull()) {
                result.add(propNode.isTextual() ? propNode.asText() : propNode.toString());
            }
        }

        return result;
    }

    /**
     * Suit le chemin du claim dans le userinfo, segment par segment, en entrant dans les tableaux
     * et en lisant une fois le texte qui contient un objet ou un tableau JSON
     * (le claim SubjectRefPro de Pro Santé Connect peut arriver sous forme de chaîne).
     */
    private static List<JsonNode> resolveClaim(JsonNode userInfo, String claimPath) {
        List<JsonNode> current = new ArrayList<>();
        if (userInfo == null) {
            return current;
        }
        current.add(userInfo);
        for (String segment : claimPath.split("\\.", -1)) {
            List<JsonNode> next = new ArrayList<>();
            for (JsonNode node : current) {
                for (JsonNode found : JsonPaths.walk(node, segment)) {
                    next.add(parseIfJsonText(found));
                }
            }
            current = next;
        }
        return current;
    }

    /** Un nœud texte qui contient un objet ou un tableau JSON est lu une fois ; sinon inchangé. */
    private static JsonNode parseIfJsonText(JsonNode node) {
        if (node != null && node.isTextual()) {
            String text = node.asText().trim();
            if (text.startsWith("{") || text.startsWith("[")) {
                try {
                    return OBJECT_MAPPER.readTree(text);
                } catch (JsonProcessingException e) {
                    return node;
                }
            }
        }
        return node;
    }
}
