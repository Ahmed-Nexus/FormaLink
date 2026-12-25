# FormaLink

Projet du module Interoperability and Data Exchange, Master WISD, semestre 1,
Université Sidi Mohamed Ben Abdellah.

FormaLink proposera quatre conversions dans une interface web en français.

- XML vers JSON
- JSON vers XML
- XML vers YAML
- YAML vers XML

## État du projet

Le programme affiche un message de démarrage puis se termine. Le serveur HTTP
et les conversions restent à développer. Pour voir la page statique, ouvrir
[index.html](src/main/resources/public/index.html) dans un navigateur.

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

## Exemples et test

Les fichiers [XML](examples/etudiant.xml), [JSON](examples/etudiant.json)
et [YAML](examples/etudiant.yaml) décrivent le même étudiant. Dans ces exemples,
`@id` représente l'attribut XML `id` et la liste des modules représente
les éléments `module` répétés.

Le premier test JUnit vérifie que Jackson lit les mêmes données dans les
exemples JSON et YAML. Maven exécute ce test pendant la construction du JAR.
Pour lancer uniquement les tests, utiliser `mvn test`.
