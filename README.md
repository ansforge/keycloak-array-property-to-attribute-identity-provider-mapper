# Keycloak - Array property to attribute - Identity provider mapper

This extension provides a Custom Mapper for OpenID Connect identity provider, adding capability to select property values from a JSON object array. Result is an array of values for the considered property.

```
Example :
{
  "objects": [
    {
      "propA": "value11",
      "propB": "value12",
      "propC": "value13",
      "propD": "value14"
    },
    {
      "propA": "value21",
      "propB": "value22",
      "propC": "value23",
      "propD": "value24"
    }
  ]
}

Key = objects[].propB
Value = [ "value12", "value21" ]
```

## Compatibility

- Version `1.0.0` is compatible with Keycloak `26.X`.

## Chemins imbriqués et propriétés multiples

Le mapper lit aussi les listes imbriquées, par exemple les numéros FINESS du claim
Pro Santé Connect `SubjectRefPro.exercices[].activities[].numeroFinessSite`.

- **Chemin pointé** : `activities.numeroFinessSite` descend dans l'objet ; chaque liste rencontrée est parcourue élément par élément.
- **Propriétés multiples** : le champ `jsonProperty` accepte plusieurs valeurs (stockées séparées par `##`). Les résultats sont réunis, dans l'ordre des propriétés, puis des éléments.
- **Lecture du claim** : le claim est cherché dans l'access token, puis dans l'ID token, par le mécanisme standard de Keycloak. S'il n'y est pas, le mapper le cherche lui-même dans le userinfo, en entrant dans les listes. Un claim reçu sous forme de chaîne contenant du JSON est lu une fois.
- **Pas de données personnelles dans le journal** : le mapper n'appelle pas la lecture du userinfo de Keycloak (`AbstractJsonUserAttributeMapper.getJsonValue`). Sur une liste d'objets, celle-ci écrit chaque objet dans le journal du serveur (niveau WARN), et le userinfo entier au niveau DEBUG : pour Pro Santé Connect, les noms, professions et lieux d'exercice des professionnels.
- **Limite** : dans le userinfo, les points échappés (`\.`) et les index de tableau (`[0]`) dans un nom de claim ne sont pas gérés ; chaque point sépare deux niveaux et chaque liste est parcourue en entier.
- **Règles de sortie** : texte uniquement, espaces de début et de fin retirés ; les nombres et booléens deviennent du texte ; les objets sont ignorés ; les valeurs vides sont retirées ; les doublons sont retirés (la première occurrence est gardée).
- **Mode historique** : avec une seule propriété sans point, le claim est lu comme dans la version 1.0.0 (access token, ID token, puis userinfo, tous par Keycloak) ; si Keycloak le trouve, le résultat est exactement celui de la version 1.0.0 (valeurs vides et objets sérialisés conservés, doublons conservés).

Identifiant du fournisseur et clés de configuration inchangés : `array-property-to-attribute-mapper`, `claim`, `jsonProperty`, `user.attribute`.

### Exemple : hub Pro Santé Connect

| Paramètre | Valeur |
|---|---|
| Claim | `SubjectRefPro.exercices` |
| Propriété à extraire (deux valeurs) | `activities.numeroFinessSite` et `activities.numeroFinessetablissementJuridique` |
| Attribut utilisateur cible | `psc_finess` |
| Sync mode | `FORCE` |

Valeur stockée de `jsonProperty` (par exemple pour une configuration par l'API d'administration ou par Terraform) : `activities.numeroFinessSite##activities.numeroFinessetablissementJuridique`.

Résultat : tous les FINESS de site, puis les FINESS d'établissement juridique non vides, sans doublon, dans l'attribut multivalué `psc_finess`.

## Install

As other [Keycloak SPI](https://www.keycloak.org/docs/latest/server_development/index.html#_implementing_spi),
* put jar file in ```/providers``` folder
* if Keycloak server il already started, stop it
* to take into account this new provider, launch following command ```/bin/kc.sh build```
* and start Keycloak server again ```/bin/kc.sh start```

## Settings

Connect to Keycloak admin console.
Select Identity Provider where you want to set up a new mapper :
![Select Identity Provider](/assets/keycloak-idp-mapper-1.jpg)
Click on **Add mapper** button and select **Array property to attribute** :
![Add new Identity Provider Mapper](/assets/keycloak-idp-mapper-2.jpg)
Set up your mapper config :
![Set Identity Provider Mapper Config](/assets/keycloak-idp-mapper-3.jpg)

## Development

### Build

To build your local package, execute following command ```mvnw package```

Sans Java installé, la même chose dans Docker (image `maven:3.9-eclipse-temurin-21`, fixée par son digest), tests compris :

```
docker run --rm -u "$(id -u):$(id -g)" -v "$PWD":/src -v "$HOME/.cache/m2-docker":/m2 -e MAVEN_CONFIG=/m2 -e HOME=/tmp -w /src maven@sha256:99e61abcff91a9b1333463bd8451fb18495d6eba9250ac66a338b518f8278320 mvn -B -Dmaven.repo.local=/m2 verify
```

### Container

To test a provider, set version of your provider (jar file) in .env file :
```MAPPER_VERSION=1.0.0```

Then launch a Keycloak instance in a Docker container ```docker compose --env-file .env up```
