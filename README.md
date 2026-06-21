# Olympus OIR Explorer

Java 21 + JavaFX desktop application for manual inspection and safe metadata editing of Olympus `.oir` microscopy files.

## Features

- Opens and validates `.oir` files without Bio-Formats or Olympus SDKs.
- Manually scans the OIR binary payload for:
  - OIR/Olympus signature markers.
  - XML metadata blocks in UTF-8, UTF-16LE, and UTF-16BE.
  - Embedded PNG, JPEG, GIF, BMP, and TIFF image streams.
  - Thumbnail candidates based on decoded image dimensions.
  - Unclassified binary regions, preserving offsets and lengths.
- Displays XML metadata as both a tree and readable path/value text.
- Searches XML nodes and values.
- Edits leaf XML values and attributes.
- Adds new XML child tags after user confirmation.
- Removes selected XML tags after user confirmation.
- Regenerates/updates the active XSD after XML tag additions or removals.
- Validates edited XML against a generated or user-provided XSD.
- Exports modified OIR files while preserving the original binary layout.
- Exports embedded images.
- Logs all operations to `logs/oir-explorer.log` and the in-app Logs tab.
- Scans large OIR files in bounded chunks instead of loading the whole file into memory.

## Important Export Rule

The exporter is intentionally conservative. It first copies the original file, then rewrites XML only inside the original XML byte allocation. If edited XML becomes larger than the original block, export is stopped instead of relocating proprietary binary data and risking corruption.

## Run

```powershell
mvn javafx:run
```

## Build

```powershell
mvn clean package
```

## Test And Coverage

Run JUnit tests and generate the JaCoCo coverage report:

```powershell
mvn clean test
```

Coverage output:

```text
target/site/jacoco/index.html
target/site/jacoco/jacoco.xml
target/site/jacoco/jacoco.csv
```

Current focused tests cover XML tag add/remove, generated XSD updates, XML validation, and byte-preserving OIR export patching.

The project uses OpenJFX through Maven:

```xml
org.openjfx:javafx-controls:21
org.openjfx:javafx-graphics:21
```

## Notes

OIR is proprietary and may contain non-standard or compressed image payloads beyond standard encoded streams. This application does not claim Bio-Formats-level decoding. It gives a transparent, byte-preserving inspection and metadata editing workflow for discovered XML and standard embedded image streams.
