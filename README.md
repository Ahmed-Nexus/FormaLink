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

## État du projet

Le programme principal affiche un message de démarrage puis se termine.
Le serveur HTTP et l'interface interactive restent à développer.
Pour voir la page statique, ouvrir
[index.html](src/main/resources/public/index.html) dans un navigateur.

## Architecture du moteur

Les quatre méthodes utilisent le même arbre Jackson `JsonNode` en mémoire.
Pour lire le XML, `xmlToTree` parcourt le DOM avec `elementToJson`. Jackson
écrit ensuite cet arbre au format demandé avec `ObjectMapper` ou `YAMLMapper`.
Dans l'autre sens, `parseJson` et `parseYaml` fournissent un arbre à
`treeToXml`, qui construit le DOM et produit le XML indenté. Les conversions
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

Le terminal affiche « Lancement de FormaLink. ».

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

La dernière commande retire le lecteur temporaire. Les fichiers restent en place.

## Exemples et tests

Les fichiers [XML](examples/etudiant.xml), [JSON](examples/etudiant.json)
et [YAML](examples/etudiant.yaml) décrivent le même étudiant. Dans ces exemples,
`@id` représente l'attribut XML `id` et la liste des modules représente
les éléments `module` répétés.

Les tests JUnit couvrent les quatre conversions, les allers-retours avec JSON
et YAML, les entrées refusées et la cohérence des fichiers d'exemple.
Maven les exécute pendant la construction du JAR. Pour les lancer séparément,
utiliser `mvn test`.
