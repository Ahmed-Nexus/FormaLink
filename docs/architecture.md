# Architecture de FormaLink

[Retour au README](../README.md) · [Sources Java](../src/main/java/ma/wisd/formalink) · [Interface](../src/main/resources/public)

## 1. Architecture générale

Le serveur HTTP du JDK distribue les ressources du JAR et reçoit les demandes de conversion.
Le navigateur envoie le document dans le champ `content` d’une requête JSON, quel que soit son format.

```mermaid
flowchart TB
    subgraph Web["Navigateur"]
        App["app.js · interactions et requêtes"]
        Editors["editors.js · éditeurs et compteurs"]
        Explorer["explorer.js · arbre et correspondances"]
        App --> Editors
        App -->|"XML ↔ JSON"| Explorer
    end
    subgraph Java["JAR Java 21"]
        Server["Server · HttpServer du JDK"]
        Public["Ressources public/ et exemples"]
        Converter["Converter · choix du traitement"]
        Reader["XmlReader · DOM vers JsonNode"]
        Writer["XmlWriter · JsonNode vers DOM"]
        Jackson["Jackson · ObjectMapper et YAMLMapper"]
        Server -->|"GET"| Public
        Server -->|"Conversion"| Converter
        Converter --> Reader
        Converter --> Writer
        Converter --> Jackson
    end
    App -->|"POST /api/convert"| Server
    Server -->|"Réponse JSON"| App
```

`GET /api/health` répond directement depuis `Server`. L’explorateur utilise le JSON source
ou le résultat JSON de la conversion réussie. La fonction récursive `visitNode` construit
l’arbre et les correspondances dans le navigateur, sans nouvel appel au serveur.

## 2. Classes Java

Le diagramme présente les principales méthodes statiques. Le signe `+` indique une méthode
publique, `~` un accès limité au paquet et `-` une méthode privée.

```mermaid
classDiagram
    direction TB
    class Server {
        +main(String[] args) void$
        ~createServer(InetSocketAddress address) HttpServer$
        -handleConversion(HttpExchange exchange) void$
        -convert(String from, String to, String content) String$
    }
    class Converter {
        +xmlToJson(String xml) String$
        +jsonToXml(String json) String$
        +xmlToYaml(String xml) String$
        +yamlToXml(String yaml) String$
        -parseJson(String json) JsonNode$
        -parseYaml(String yaml) JsonNode$
    }
    class XmlReader {
        ~read(String xml) JsonNode$
        -parseXml(String xml) Document$
        -elementToJson(Element element) JsonNode$
        -addChild(ObjectNode parent, String name, JsonNode value) void$
    }
    class XmlWriter {
        ~treeToXml(JsonNode root) String$
        -nodeToElement(Document, String, JsonNode, int) Element$
        -writeXml(Document document) String$
    }
    Server ..> Converter : appelle
    Converter ..> XmlReader : lit le XML
    Converter ..> XmlWriter : produit le XML
```

**Séparation des responsabilités.** `Server` vérifie la requête et choisit l’une des quatre
méthodes publiques de `Converter`. Il lit au plus 1 000 001 octets pour détecter un
dépassement de la limite de 1 000 000 d’octets même sans en-tête `Content-Length`.
Le moteur fonctionne indépendamment de HTTP. `XmlReader` analyse le XML et regroupe les
enfants de même nom. `XmlWriter` crée les éléments et attributs du DOM puis sérialise le document en XML.

**Représentation intermédiaire.** Un `JsonNode` est un nœud Jackson en mémoire.
Un objet porte des propriétés, un tableau conserve une suite de valeurs et une feuille
contient une valeur simple. Cette représentation permet de partager le même parcours du DOM
pour les sorties JSON et YAML. Dans l’autre sens, les deux lecteurs alimentent le même
`XmlWriter`. La conversion YAML ne passe donc pas par du texte JSON.

**Limites du moteur.** Chaque entrée est limitée à 1 000 000 d’unités UTF-16.
La profondeur XML et l’imbrication YAML sont limitées à 500 niveaux. Le lecteur YAML
accepte au plus 50 000 jetons Jackson. À la génération du XML, une liste est limitée
à 10 000 éléments et à 1 000 000 de caractères pour le nom répété.

## 3. Séquence XML vers JSON

```mermaid
sequenceDiagram
    actor U as Utilisateur
    participant A as app.js
    participant S as Server
    participant C as Converter
    participant R as XmlReader
    participant E as explorer.js
    U->>A: Cliquer sur Convertir
    A->>S: POST /api/convert (xml, json, contenu)
    S->>S: Lire et vérifier la requête
    S->>C: xmlToJson(xml)
    C->>R: read(xml)
    R->>R: parseXml(xml)
    alt Document accepté
        R->>R: elementToJson(racine) et parcours récursif
        R-->>C: JsonNode avec la propriété racine
        C->>C: writeJson(arbre)
        C-->>S: Texte JSON indenté
        S-->>A: HTTP 200, success et result
        A->>A: Afficher le résultat si la saisie est inchangée
        A->>E: enableExplorer(result.value, notify)
        E->>E: buildExplorer puis visitNode
        E-->>U: Arbre et correspondances
    else XML incorrect ou structure refusée
        R-->>C: IllegalArgumentException
        C-->>S: Propagation de l’erreur
        S-->>A: HTTP 400, success à false et message
        A-->>U: Afficher le message sans ancien résultat
    end
```

À chaque modification, `app.js` incrémente `revision` et vide le résultat et l’explorateur.
Une réponse obsolète est ignorée avant tout affichage.

Dans [l’exemple étudiant](../src/main/resources/public/examples/etudiant.xml), le deuxième
élément `module` correspond à `/etudiant/modules/module[2]` et à
`$["etudiant"]["modules"]["module"][1]`. Les deux chemins désignent *Données et graphes*.
[Voir la correspondance dans l’interface](screenshots/xml-json-mapping.jpg).
