# FormaLink

Projet du module Interoperability and Data Exchange, Master WISD, semestre 1,
Université Sidi Mohamed Ben Abdellah.

FormaLink propose quatre conversions de données en Java.

| Conversion | Méthode |
| --- | --- |
| XML vers JSON | `Converter.xmlToJson(xml)` |
| JSON vers XML | `Converter.jsonToXml(json)` |
| XML vers YAML | `Converter.xmlToYaml(xml)` |
| YAML vers XML | `Converter.yamlToXml(yaml)` |

## Utiliser l'atelier

Après le [démarrage du serveur](#compiler-et-exécuter), ouvrir
[FormaLink](http://localhost:8080/). L’atelier affiche **Étudiant WISD** en XML.
Le résultat reste vide jusqu’à la première conversion.

1. Choisir les formats source et cible. L'un des deux est toujours XML.
2. Choisir un document modifiable dans **Exemples**, coller un document dans
   **Source** ou importer un fichier UTF-8. Les extensions
   `.xml`, `.json`, `.yaml` et `.yml` déterminent le format source. Un fichier
   `.txt` conserve le format choisi. La limite de 1 Mo vaut aussi pour la requête complète.
3. Cliquer sur **Convertir** ou utiliser `Ctrl + Entrée` (`Cmd + Entrée` sur Mac).
4. Copier le résultat ou le télécharger sous le nom `resultat.xml`, `resultat.json`
   ou `resultat.yaml`. **Inverser les formats** déplace le résultat dans la source
   et vide la sortie. Sans résultat, la saisie personnelle est conservée.
   Un exemple intact est chargé dans le nouveau format source.

Seul le choix du thème clair ou sombre est mémorisé dans `localStorage`.
Un rechargement de la page rétablit l’exemple étudiant.

Modifier la source efface le résultat précédent. Les compteurs et les numéros
de lignes suivent le texte de chaque éditeur. Au-delà de 30 000 caractères,
l'éditeur affiche le texte sans coloration pour limiter le travail du navigateur.

## Explorer les données

Après une conversion réussie entre XML et JSON, ouvrir le volet sous les éditeurs.
Il lit le JSON renvoyé par Java ou, dans le sens inverse, le JSON saisi.
Tout le parcours se fait dans le navigateur, sans nouvelle requête.
Le volet disparaît après une modification, une erreur ou le choix de YAML.

Dans **Structure**, déplier un objet ou un tableau pour suivre ses enfants.
Les commandes **Tout développer** et **Tout réduire** agissent sur les branches
affichées. L’arbre montre au maximum 200 nœuds sur 16 niveaux, racine `$` comprise.

Dans **Correspondances**, sélectionner une ligne pour lire l’explication.
Les 30 premières valeurs simples sont présentées dans l’ordre du parcours.
Les deux vues signalent séparément leurs limites d’affichage.

| Chemin XML | Chemin JSON | Valeur |
| --- | --- | --- |
| `/etudiant/@id` | `$["etudiant"]["@id"]` | `001` |
| `/etudiant/modules/module[1]` | `$["etudiant"]["modules"]["module"][0]` | Interopérabilité Web |
| `/bibliotheque/livre[1]/prix/text()` | `$["bibliotheque"]["livre"][0]["prix"]["#text"]` | `95.50` |

La fonction récursive `visitNode` crée une branche pour chaque objet ou tableau.
Elle prolonge les deux chemins avant de visiter chaque enfant. Une valeur simple
termine la branche et fournit une ligne du tableau. Une chaîne vide apparaît
sous la forme `""`. Un objet vide ne fournit aucune valeur simple.

Les chemins illustrent les conventions de FormaLink. Ils ne sont pas évalués
par un moteur XPath ou JSONPath et ne garantissent pas un aller-retour identique.
Pour les nombres JSON, l’explorateur utilise l’écriture d’origine lorsque le
navigateur fournit `context.source` à `JSON.parse`. Sur les navigateurs plus
anciens, l’affichage de grands nombres peut être arrondi par JavaScript.

## Architecture du moteur

Les quatre méthodes utilisent le même arbre Jackson `JsonNode` en mémoire.
Pour lire le XML, `Converter` confie le parcours du DOM à `XmlReader`. Jackson
écrit ensuite cet arbre au format demandé avec `ObjectMapper` ou `YAMLMapper`.
Dans l'autre sens, `parseJson` et `parseYaml` fournissent un arbre à
`XmlWriter`, qui construit le DOM et produit le XML indenté. Les conversions
avec YAML ne génèrent aucun texte JSON intermédiaire.

## Conversion XML vers JSON

Le convertisseur parcourt les éléments du DOM et construit un arbre JSON avec
Jackson. La racine conserve son nom. Les éléments de même nom sous un même parent
sont regroupés dans un tableau, dans leur ordre de lecture.

Par exemple, `<prix devise="MAD">150</prix>` donne le résultat suivant.

```json
{
  "prix": {
    "@devise": "MAD",
    "#text": "150"
  }
}
```

Le préfixe `@` distingue les attributs des éléments enfants. Le champ `#text`
conserve le texte d'un élément qui a aussi des attributs. Les valeurs restent
des chaînes, y compris `001`. Les espaces en début et en fin de texte sont
retirés. Un élément vide sans attribut donne `""`.

Le convertisseur refuse les espaces de noms, les DTD et les éléments qui
mélangent du texte significatif et des éléments enfants. La profondeur est
limitée à 500 niveaux pour protéger le parcours récursif.

## Conversion JSON vers XML

Jackson lit un objet JSON contenant une seule propriété racine. Son nom devient
celui de l'élément racine. Le convertisseur crée les éléments et les attributs
en mémoire dans un document DOM. Le transformateur XML se charge ensuite de
l'échappement et de l'indentation.

```json
{
  "etudiant": {
    "@id": "001",
    "nom": "Ahmed",
    "module": ["XML", "Java"],
    "ville": null
  }
}
```

```xml
<etudiant id="001">
    <nom>Ahmed</nom>
    <module>XML</module>
    <module>Java</module>
    <ville/>
</etudiant>
```

- Chaque propriété ordinaire crée un enfant. Un tableau crée un enfant du même
  nom pour chaque valeur, dans l'ordre du tableau.
- Une clé préfixée par `@` définit un attribut. La clé `#text` définit le texte
  de l'élément. Ces deux formes acceptent uniquement des valeurs simples.
  Pour un attribut ou pour `#text`, `null` donne une chaîne vide.
- Les nombres et les booléens deviennent du texte. Pour conserver un identifiant
  tel que `001`, il faut l'écrire entre guillemets dans le JSON.

Le convertisseur refuse les clés dupliquées, les noms ou caractères interdits
en XML, les espaces de noms et la présence de `#text` avec des enfants.
Les tableaux vides, les tableaux à la racine et les tableaux placés directement
dans un autre tableau sont refusés. Un objet dans un tableau peut lui-même
contenir une propriété de type tableau. La limite de 500 niveaux s'applique
également aux éléments XML créés.

## XML et YAML

La même convention s'applique aux attributs, au texte et aux listes. Par exemple,
le document suivant contient deux éléments `module` sous un même parent.

```xml
<etudiant id="001">
    <nom>Ahmed</nom>
    <master>WISD</master>
    <module>XML</module>
    <module>Java</module>
</etudiant>
```

```yaml
etudiant:
  "@id": "001"
  nom: Ahmed
  master: WISD
  module:
    - XML
    - Java
```

Les clés `"@id"` et `"#text"` doivent être entre guillemets en YAML.
À la lecture, le convertisseur conserve le texte des valeurs numériques
dans un tampon Jackson en mémoire (`TokenBuffer`). Ainsi, même un code
écrit `001` sans guillemets garde ses zéros en XML. À l'écriture, FormaLink
entoure ces chaînes de guillemets. Une valeur YAML `null` ou `~` produit
un élément vide. Pour conserver le mot « null », écrire `"null"`.

Le moteur attend un seul document YAML avec une seule propriété racine.
Il refuse les clés dupliquées, les alias, les types explicites sur les valeurs
et les structures incompatibles avec le XML décrites plus haut.

## Limites de traitement

| Contrôle | Limite |
| --- | --- |
| Taille de chaque entrée XML, JSON ou YAML | 1 000 000 unités UTF-16 (`String.length()`) |
| Profondeur du XML | 500 niveaux |
| Imbrication des objets et listes YAML | 500 niveaux |
| Lecture YAML | 50 000 unités syntaxiques Jackson, dont les clés, valeurs, débuts et fins de collections |
| Liste JSON ou YAML convertie en XML | 10 000 entrées et 1 000 000 de caractères cumulés pour le nom répété |

Ces contrôles limitent le travail en mémoire. Une sortie plus volumineuse
que l'entrée peut dépasser les limites à la relecture.

## Limites de l'aller-retour

Les tests comparent les arbres XML en ignorant l'indentation. Certaines
informations peuvent changer au cours d'une conversion.

- Avec `<r><a>1</a><b/><a>2</a></r>`, le JSON regroupe les deux `a`.
  Au retour, les deux éléments `a` précèdent `b`.
- La déclaration XML, les commentaires, les instructions de traitement et
  la délimitation des sections CDATA ne sont pas conservés. Les espaces en
  bordure du texte et l'ordre des attributs peuvent changer.
- Une valeur JSON `null`, une chaîne vide et un objet vide peuvent tous donner
  le même élément vide. Un tableau à une seule valeur perd sa forme de tableau
  au retour en JSON. Les nombres et les booléens reviennent comme des chaînes.

## Compiler et exécuter

Installer le JDK 21 et Maven, puis exécuter ces commandes à la racine du projet.

```sh
mvn clean package
java -jar target/formalink.jar
```

Ouvrir [FormaLink](http://localhost:8080/) ou vérifier
[l'état du serveur](http://localhost:8080/api/health). Le serveur reste actif
jusqu'à son arrêt avec `Ctrl+C` dans le terminal de lancement.

Le serveur écoute sur toutes les interfaces réseau (`0.0.0.0`). Le port par
défaut est 8080. La variable d'environnement `PORT` permet de choisir un autre
port entre 1 et 65535. Par exemple, sous PowerShell, définir `$env:PORT = "9000"`
avant de lancer le JAR pour utiliser `http://localhost:9000/`.

Le fichier `target/formalink.jar` contient le programme, les ressources web
et les bibliothèques nécessaires à l'exécution. Java 21 suffit pour le lancer.

### Chemin du projet sous Windows

Si Java 21 affiche `Error decoding percent encoded characters` avant le démarrage,
certains caractères du chemin, notamment les emojis, peuvent être en cause.
Dans PowerShell, depuis le dossier du projet, utiliser une lettre de lecteur
libre (ici `F:`) pour accéder temporairement au même dossier.

```powershell
subst F: "$PWD"
Push-Location F:\
java -jar target/formalink.jar
Pop-Location
subst F: /D
```

Après l'arrêt du serveur, exécuter les deux dernières commandes pour revenir
au dossier initial et retirer le lecteur temporaire. Les fichiers restent en place.

## API HTTP

| Méthode | Chemin | Réponse |
| --- | --- | --- |
| GET | `/` | Page HTML |
| GET | `/style.css` | Feuille de style |
| GET | `/app.js` | Interactions et appels à l’API |
| GET | `/editors.js` | Affichage, coloration et compteurs des éditeurs |
| GET | `/explorer.js` | Arbre et correspondances XML et JSON |
| GET | `/examples/{nom}.{format}` | Fichier d’exemple en UTF-8 |
| GET | `/api/health` | `{"status":"ok"}` |
| POST | `/api/convert` | Résultat de la conversion ou message d'erreur en JSON |

Envoyer un objet JSON encodé en UTF-8 avec trois chaînes non vides.
`from` et `to` désignent les formats en minuscules (`xml`, `json` ou `yaml`).
Une des deux extrémités doit être XML et les formats doivent être différents.
`content` contient le texte du document à convertir, même pour un document JSON.

Dans un second terminal PowerShell, essayer cette requête.

```powershell
$body = @{
    from = "xml"
    to = "json"
    content = "<nom>Ahmed</nom>"
} | ConvertTo-Json

$response = Invoke-RestMethod -Uri "http://localhost:8080/api/convert" -Method Post -ContentType "application/json; charset=utf-8" -Body $body
$response.result
```

En cas de succès, `success` vaut `true` et `result` contient le texte converti,
avec son indentation. En cas d'erreur, `success` vaut `false` et `message`
explique le problème en français, avec sa position si elle est disponible.

| Statut HTTP | Signification |
| --- | --- |
| 200 | Requête réussie |
| 400 | Requête, direction ou document incorrect |
| 404 | Route inconnue |
| 405 | Méthode non autorisée. L'en-tête `Allow` indique la méthode attendue. |
| 413 | Corps de la requête supérieur à 1 000 000 d'octets |
| 500 | Erreur interne du serveur |

La limite HTTP de 1 Mo inclut les champs de la requête, les guillemets et
les caractères d'échappement. Elle s'applique aussi aux envois sans taille
annoncée. Le serveur traite les documents en mémoire, sans enregistrer leur
contenu sur disque ni dans les journaux. Les réponses JSON portent l'en-tête
`Cache-Control: no-store`.

## Exemples et tests

Les jeux de données sont fictifs. Chaque ligne du tableau regroupe trois
représentations du même document. Le menu charge directement le fichier
du format source. Pour essayer une modification, changer une valeur dans
l’éditeur et lancer la conversion. Les fichiers d’origine restent intacts.

| Exemple | Point à observer | Fichiers |
| --- | --- | --- |
| Étudiant WISD | L’identifiant `"001"` reste une chaîne et les trois éléments `module` forment une liste. | [XML](src/main/resources/public/examples/etudiant.xml) · [JSON](src/main/resources/public/examples/etudiant.json) · [YAML](src/main/resources/public/examples/etudiant.yaml) |
| Bibliothèque universitaire | Chaque prix distingue `@devise` et `#text`. Le `&amp;` du deuxième titre devient `&`. | [XML](src/main/resources/public/examples/bibliotheque.xml) · [JSON](src/main/resources/public/examples/bibliotheque.json) · [YAML](src/main/resources/public/examples/bibliotheque.yaml) |
| Catalogue de produits | Chaque produit porte un attribut `reference`. Le prix `"85.00"` et le stock `"0"` gardent leur forme textuelle. | [XML](src/main/resources/public/examples/catalogue.xml) · [JSON](src/main/resources/public/examples/catalogue.json) · [YAML](src/main/resources/public/examples/catalogue.yaml) |

**[Document incorrect](src/main/resources/public/examples/incorrect.xml)** est un exercice réservé au XML.
Le choisir active la source XML. Passer ensuite à une autre source sans avoir
modifié le document rétablit l’exemple étudiant dans le format choisi.
Cliquer sur **Convertir**, repérer la ligne signalée, remplacer `</module>`
par `</semestre>` puis relancer la conversion.

Les tests JUnit couvrent les quatre conversions, les allers-retours avec JSON
et YAML, les entrées refusées et la cohérence des fichiers d'exemple.
`ServerTest` démarre un serveur local sur un port temporaire et lui envoie
des requêtes avec le client HTTP du JDK. Ces tests ne nécessitent aucun serveur
déjà lancé. Maven exécute tous les tests pendant la construction du JAR.
Pour les lancer séparément, utiliser `mvn test`.
