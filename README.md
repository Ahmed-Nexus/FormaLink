# FormaLink

**XML ↔ JSON · XML ↔ YAML** &nbsp; | &nbsp; Java 21 · Maven · Vanilla JavaScript

[**Live Demo**](https://formalink-production.up.railway.app/) · [Quick start](#getting-started) · [Screenshots](#screenshots) · [API example](#api-example) · [Architecture diagrams (FR)](docs/architecture.md)

The demo may take a moment to wake up. Try the built-in examples or use non-sensitive data.

## Overview

FormaLink is a web app for converting documents and learning how their structure changes.
Take the second `<module>` in a student record. The **data explorer** shows why its XML
position is `[2]`, where to find it at index `[1]` in JSON, and which value both paths identify.

I built FormaLink for the *Interoperability and Data Exchange* course in the WISD
master’s program at Sidi Mohamed Ben Abdellah University. The interface is in French.

## Features

- Convert XML to JSON or YAML and back. Swap formats to reuse the last result.
- Inspect objects and arrays in a collapsible tree. Select a row in **Correspondances** to explain an XML/JSON mapping.
- Edit [sample documents](src/main/resources/public/examples), paste text, or import UTF-8 files. Copy or download the result.
- Work in light or dark mode with syntax highlighting, line numbers and error locations when available.

## Screenshots

**XML to JSON** · The student ID keeps its leading zeros and the three modules become an array.

![Student record converted from XML to JSON in the FormaLink editors](docs/screenshots/xml-to-json.jpg)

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

`Server` serves static files and routes requests to `Converter`. Both conversion paths
share a Jackson `JsonNode` tree. `XmlReader` builds it from the XML DOM, while `XmlWriter`
turns it back into a DOM. YAML conversions use the tree directly.

The explorer runs in the browser using the JSON input or result. It makes no additional API call.
[Read the architecture notes and three Mermaid diagrams in French](docs/architecture.md).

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

Open [localhost:8080](http://localhost:8080/), click **Convertir** or press
**Ctrl + Enter** (**Cmd + Enter** on macOS), then open **Correspondances** under the editors.
Select `/etudiant/modules/module[2]` to trace *Données et graphes*.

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

| XML | JSON and YAML |
| --- | --- |
| Root element | A single top-level property with the same name |
| Child elements | Nested properties, grouped into arrays for repeated names |
| Attribute | A key prefixed with `@`, such as `@id` |
| Text with attributes | The `#text` property |
| Text or an empty tag without attributes | A string such as `"001"` or `""` |

In the reverse direction, numbers and booleans become text and a `null` element value
creates an empty tag. Quote keys such as `"@id"` and `"#text"` in YAML.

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

If FormaLink helped you understand a mapping, click **Star** at the top of this repository
to find it again in your GitHub stars.
