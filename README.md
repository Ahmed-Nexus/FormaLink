# FormaLink

Projet du module Interoperability and Data Exchange, Master WISD, semestre 1,
Université Sidi Mohamed Ben Abdellah.

FormaLink proposera quatre conversions dans une interface web en français.

- XML vers JSON
- JSON vers XML
- XML vers YAML
- YAML vers XML

## État du projet

La conversion XML vers JSON est disponible en Java avec `Converter.xmlToJson(xml)`.
Le programme principal affiche un message de démarrage puis se termine.
Le serveur HTTP et les trois autres conversions restent à développer.
Pour voir la page statique, ouvrir
[index.html](src/main/resources/public/index.html) dans un navigateur.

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

Les tests JUnit comparent le résultat de la conversion XML au JSON attendu,
vérifient les cas de refus et comparent les exemples JSON et YAML.
Maven les exécute pendant la construction du JAR. Pour les lancer séparément,
utiliser `mvn test`.
