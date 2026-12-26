<h1 align="center">FormaLink</h1>

<p align="center">
  <strong>XML ↔ JSON &nbsp; · &nbsp; XML ↔ YAML</strong><br>
  Convert a document, then follow a value from an XML tag to its place in JSON.
</p>

<p align="center">
  <a href="https://formalink-production.up.railway.app/"><strong>🚀 Open the live demo</strong></a>
  &nbsp; · &nbsp; <a href="#getting-started">Run locally</a>
  &nbsp; · &nbsp; <a href="#architecture">Architecture</a>
  &nbsp; · &nbsp; <a href="#api-example">API example</a>
</p>

[![FormaLink showing a student record in XML and the converted JSON side by side](docs/screenshots/xml-to-json.jpg)](https://formalink-production.up.railway.app/)

## Overview

FormaLink is a Java web app for converting XML to JSON or YAML and back.
For XML ↔ JSON, its interactive explorer shows the two paths that lead to the same value.

I built FormaLink for the *Interoperability and Data Exchange* course in the WISD
master’s program at Sidi Mohamed Ben Abdellah University. The interface is in French.

## 🔎 Follow one value

1. Open the [live demo](https://formalink-production.up.railway.app/) and click **Convertir** with the student example already loaded.
2. Scroll down to **Explorer les données**. In **Structure**, find the three courses under `modules`.
3. Switch to **Correspondances** and select `/etudiant/modules/module[2]`.

The [student record](src/main/resources/public/examples/etudiant.xml) contains three `<module>` elements.
FormaLink groups them into one [JSON array](src/main/resources/public/examples/etudiant.json).

```text
etudiant                         XML position    JSON index
└── modules
    ├── Interopérabilité Web         [1]            [0]
    ├── Données et graphes           [2]            [1]   ← selected
    └── Programmation Java           [3]            [2]
```

**Why do the numbers change?** XPath counts from 1. JSON arrays count from 0.
Both paths below point to the same course.

```mermaid
flowchart TD
    X["XML · /etudiant/modules/module[2]"] --> V(["Données et graphes"])
    J["JSON · $[#quot;etudiant#quot;][#quot;modules#quot;][#quot;module#quot;][1]"] --> V
    style X fill:#e6f4ef,stroke:#086657,color:#172b39
    style J fill:#fff1e8,stroke:#b75d35,color:#172b39
    style V fill:#086657,stroke:#086657,color:#ffffff
```

The demo may take a moment to wake up. Use the built-in examples or non-sensitive data.

## Features

- **Start with a sample.** Edit a [student record, university library or product catalogue](src/main/resources/public/examples), paste text or import a UTF-8 file.
- **Reuse a result.** Swap formats to convert it back, copy it or download it.
- **Inspect the structure.** Expand objects and arrays, then select a path to see how FormaLink mapped it.
- **Find mistakes.** The editors show line numbers, syntax highlighting and error locations when available.

## Screenshots

Select a screenshot to view it at full size.

| Interactive tree | XML and JSON paths |
| --- | --- |
| [![Expanded student object, ID attribute and module array](docs/screenshots/data-explorer.jpg)](docs/screenshots/data-explorer.jpg) | [![Selected second module and its zero-based JSON index](docs/screenshots/xml-json-mapping.jpg)](docs/screenshots/xml-json-mapping.jpg) |
| **XML to YAML** | **Dark mode · JSON to XML** |
| [![Product catalogue with quoted prices and stock levels in YAML](docs/screenshots/xml-to-yaml.jpg)](docs/screenshots/xml-to-yaml.jpg) | [![Student record converted back to XML in dark mode](docs/screenshots/dark-mode.jpg)](docs/screenshots/dark-mode.jpg) |

## Technologies

| Layer | Tools |
| --- | --- |
| Server | Java 21, JDK `HttpServer` |
| Conversion | DOM, JAXP Transformer, Jackson Databind and Jackson Dataformat YAML |
| Browser | HTML5, CSS, vanilla JavaScript modules and SVG |
| Build and tests | Maven, Maven Shade Plugin and JUnit Jupiter |

## Architecture

### One tree for four conversions

Read the arrows from left to right for XML input. Follow them back for JSON or YAML input.

```mermaid
flowchart LR
    X["XML"] <-->|"XmlReader / XmlWriter"| T(["JsonNode tree"])
    T <-->|"ObjectMapper"| J["JSON"]
    T <-->|"YAMLMapper"| Y["YAML"]
    style X fill:#e6f4ef,stroke:#086657,color:#172b39
    style T fill:#086657,stroke:#086657,color:#ffffff
    style J fill:#fff1e8,stroke:#b75d35,color:#172b39
    style Y fill:#fff1e8,stroke:#b75d35,color:#172b39
```

- **Reading XML.** Java builds a tree of XML elements called the DOM. `XmlReader` visits each element and turns it into a Jackson `JsonNode` containing an object, an array or a value.
- **Writing JSON or YAML.** Jackson writes the same tree in the selected format. YAML goes straight from the tree to text.
- **Going back to XML.** Jackson reads JSON or YAML into a tree. `XmlWriter` creates the XML elements, attributes and text from that tree.

### What happens when you click Convertir?

```mermaid
sequenceDiagram
    participant B as Browser
    participant S as Server
    participant C as Converter
    B->>S: POST /api/convert with XML
    S->>C: xmlToJson(xml)
    C-->>S: Formatted JSON
    S-->>B: HTTP 200 with the result
    B->>B: Display JSON and build the explorer
```

`Server` handles HTTP. `Converter` handles the document. The browser builds the explorer from
the JSON input or result, so opening a branch needs no extra request.

[See the full architecture, Java classes and error flow in French](docs/architecture.md).

## Project Structure

```text
pom.xml
src/
├── main/java/ma/wisd/formalink/   Server, Converter, XmlReader, XmlWriter
├── main/resources/public/         HTML, CSS, JS modules and examples/
└── test/java/ma/wisd/formalink/   ConverterTest and ServerTest
docs/
├── architecture.md
└── screenshots/
```

## Getting Started

With **JDK 21** and **Maven** installed, run these commands from the project root.

```sh
mvn clean package
java -jar target/formalink.jar
```

Open [localhost:8080](http://localhost:8080/) and click **Convertir** or press
**Ctrl + Enter** (**Cmd + Enter** on macOS).

On Windows, if Java reports `Error decoding percent encoded characters`, copy the standalone
JAR to a folder with a simple ASCII path and run it there.

## API Example

Send a JSON request to `POST /api/convert`. The `content` field holds the document as text.

```sh
curl -X POST http://localhost:8080/api/convert \
  -H 'Content-Type: application/json' \
  -d '{"from":"xml","to":"json","content":"<prix devise=\"MAD\">95.50</prix>"}'
```

On success, `success` is `true` and `result` is a string containing the formatted document.
For this request, parsing that string gives the following object.

```json
{
  "prix": {
    "@devise": "MAD",
    "#text": "95.50"
  }
}
```

Invalid input returns HTTP 400 with `success: false` and a French `message`.
A request body over 1,000,000 bytes, including the JSON envelope, returns HTTP 413.

## Mapping Rules

In the price example above, `@devise` holds the currency and `#text` holds the amount.
The prefix keeps an attribute distinct from a child element with the same name.

| XML fragment | JSON fragment | What changes |
| --- | --- | --- |
| `<nom>Lina</nom>` | `"nom": "Lina"` | The tag name becomes a key. |
| `id="001"` | `"@id": "001"` | The attribute keeps its leading zeros. |
| `<prix devise="MAD">95.50</prix>` | `"prix": {"@devise": "MAD", "#text": "95.50"}` | The text and attribute share one object. |
| `<module>XML</module><module>Java</module>` | `"module": ["XML", "Java"]` | Repeated siblings form an array. |
| `<note/>` | `"note": ""` | An empty tag becomes an empty string. |

The root element becomes the single top-level key. [YAML uses the same rules](src/main/resources/public/examples/etudiant.yaml),
with quotes around keys such as `"@id"` and `"#text"`. When converting back to XML,
numbers and booleans become text and a `null` element value creates an empty tag.

## Testing

```sh
mvn clean test
```

`ConverterTest` checks mappings, round trips and invalid input. `ServerTest` starts an HTTP
server on a temporary port and checks routes, size limits and all four conversions for each sample dataset.

## Limitations

- Every conversion involves XML. The explorer is available for XML ↔ JSON only.
- Namespaces, DTDs, mixed text and child elements, duplicate keys, empty arrays and multiple YAML documents are rejected.
- Round trips can change whitespace, types and the order of interleaved siblings. A one-item array can become a single value.
- The tree displays up to 200 nodes across 16 levels. The table shows the first 30 values. Paths illustrate FormaLink’s conventions.

## Deployment

Build and run the container from the repository root.

```sh
docker build -t formalink .
docker run --rm -p 8080:8080 formalink
```

The Docker build runs the Maven tests and copies the standalone JAR into a Java 21 JRE image.
Railway builds the live demo from the `main` branch using the root `Dockerfile` and checks [`/api/health`](https://formalink-production.up.railway.app/api/health).

The standalone JAR includes the web assets and runtime dependencies. Run it with Java 21.
The server binds to `0.0.0.0` and reads `PORT` (default `8080`). Use
[`GET /api/health`](http://localhost:8080/api/health) to check for `{"status":"ok"}`.
The server processes documents in memory. The browser saves only the theme preference.

## Author

**[Ahmed Bourqia](https://github.com/Ahmed-Nexus)** · Master WISD

⭐ If FormaLink helped you understand a mapping, [give the project a star](https://github.com/Ahmed-Nexus/FormaLink) to find it again later.
