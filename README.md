[![Build Status](https://github.com/live-image-tracking-tools/geff-java/actions/workflows/build.yml/badge.svg)](https://github.com/live-image-tracking-tools/geff-java/actions/workflows/build.yml)
[![License](https://img.shields.io/badge/License-BSD%202--Clause-orange.svg)](https://opensource.org/licenses/BSD-2-Clause)

# GEFF Java

This repository contains the Java implementation of the [GEFF](https://liveimagetrackingtools.org/geff/latest/specification/) specification.

The **Graph Exchange File Format (GEFF)** is a standardized format for storing and exchanging graphs, particularly for cell tracking and lineage analysis. This Java implementation provides comprehensive support for reading and writing GEFF data using the Zarr storage format.

The specification and the reference implementation live in the [geff Python repository](https://github.com/live-image-tracking-tools/geff). geff-java aims to stay interchangeable with it, the cross-language test suite keeps the two honest.

Developers are welcome to chat publicly on the Zulip channel: https://imagesc.zulipchat.com/#narrow/channel/517314-Live-Image-Tracking-Tools

## Features

- **GEFF spec compliance** - Reads and writes GEFF v0.2 through v1.x and beyond; version validation uses a semver pattern rather than an allowlist
- **Zarr v3** - Writes [Zarr Format 3](https://zarr-specs.readthedocs.io/en/latest/v3/v3.0.0.html) containers; reads both Zarr v3 and legacy Zarr v2 containers
- **Complete data model** - Support for nodes (spatial-temporal features), edges (connections), and metadata
- **String properties** - Read and write `str` properties as Zarr v3 string datasets (`data_type: "string"` with the `vlen-utf8` codec); legacy geff-java files that encoded strings as var-length `uint8` UTF-8 are still read
- **Flexible metadata handling** - Axis-based metadata with GeffAxis objects; supports `time`, `space`, and `channel` axis types with any axis name
- **Custom axis names** - Node property paths for coordinates (t/x/y/z) are derived from `display_hints` combined with the axis names declared in `axes`, so non-standard names such as `frame`, `cell_x`, `cell_y` work out of the box; standard names are used as fallbacks when neither is declared
- **Display hints** - Full `display_hints` support (`display_horizontal`, `display_vertical`, `display_depth`, `display_time`), validated against the declared axis names
- **Property metadata** - Full `node_props_metadata` / `edge_props_metadata` support as required by the v1 spec
- **Optional properties** - Read and write properties with a `missing` mask; a property is only stored as optional if at least one value was actually missing, and the read side trusts the mask when it is present
- **Variable-length properties** - Read and write properties with `varlength: true` (e.g. polygon coordinates per node)
- **Chunking and compression** - Single uncompressed chunk by default; pass a `Compression` and a chunk size to the writer to compress (gzip, zlib, blosc, zstd) and chunk the datasets
- **Lazy, imglib2-backed properties** - Each property is exposed as a `GeffProperty<T>` backed by an imglib2 `RandomAccessibleInterval`; chunks are read on demand and cached, so files larger than memory work out of the box
- **Generic property model** - `GeffProperties` gives uniform, type-safe access to arbitrary node and edge properties, without imposing an application-specific data model
- **Annotation-based binding** - Bind your own node and edge classes to a GEFF file with `@NodeConstructor` / `@EdgeConstructor` and `@FromId` / `@FromProperty` annotations; type conversion happens automatically

## Core Classes

### GeffProperty

The central abstraction: one node or edge property, exposed lazily as an imglib2-backed array:
- `T` is the imglib2 type matching the Zarr dtype (e.g. `DoubleType` for `<f8`), or `String` for string properties
- Scalar, vector, matrix and higher-dimensional properties (see `numDimensions()`)
- Optional properties backed by a `missing` dataset (`isOptional()`)
- Variable-length properties backed by a `data` dataset (`isVarlength()`)
- Decorators to convert types or rename identifiers; legacy var-length `uint8` string datasets are exposed as `String` through `VarLengthAsStringProperty`

### GeffProperties

A collection of `GeffProperty` of one element type (nodes or edges), plus the mandatory `id` property:
- Generic read/modify/write access to arbitrary properties, without imposing an application-specific data model
- Used both by the file-level readers and writers (`PropertyReader`, `PropertyWriter`) and by the binding framework as the source for constructor parameters

### IoUtils

Opening and creating Zarr containers (see also the bridge section below):
- `openZarrReader(path)` / `createZarrWriter(path)` – the GEFF-tested way to open and create Zarr files

### PropertyReader and PropertyWriter

Reading and writing property data (the counterpart classes of the generic file I/O):
- `PropertyReader.loadProperties(n5, elementType)` – read all properties of a GEFF group into a `GeffProperties`
- `PropertyWriter.writeProperties(n5, properties, compression, chunkSize, geffGroup)` – write a `GeffProperties` back
- `loadProperty` / `writeProperty` for single properties, with explicit paths

### GeffPropertyWriter

Fluent writer that harvests property values from arbitrary application objects (`<O>`):
- Accessor methods take an object and return a property value, possibly a `Maybe` for optional properties or a `String` for string properties
- A property is stored as optional only if at least one value is actually missing (`Maybe.nothing()`), all-present optional properties are written without a `missing` mask

### Construction / ElementCreator (bind package)

Annotation-based binding of application objects to `GeffProperties`:
- `@NodeConstructor` / `@EdgeConstructor` on a static builder method, with `@FromId` and `@FromProperty("...")` parameters
- `Construction.buildElements(...)` populates your objects from a `GeffProperties`; `ElementCreator` gives step-by-step control
- Parameters may be primitives, primitive arrays, `Maybe*` / `Optional*` wrappers, `String` (from string properties, or legacy var-length `uint8`), or a `GeffProperty<?>` escape hatch

### GeffAxis

Represents axis metadata for spatial and temporal dimensions:
- Type classifications: `time`, `space`, `channel`
- Unit specifications with common constants
- Optional min/max bounds for ROI definition

### GeffMetadata

Handles GEFF metadata with schema validation:
- Version validation via semver pattern (accepts any well-formed version)
- GeffAxis array supporting any axis name and the three axis types
- Node/edge property metadata maps (`nodePropsMetadata`, `edgePropsMetadata`)
- Dynamic tracklet property name from `track_node_props["tracklet"]`
- Graph properties (directed/undirected)
- Free-form `extra` object for application-specific metadata, preserved across round trips
- `display_hints` as a `GeffDisplayHints` object, validated against the declared axis names
- `getAxisNameByType(type)` – returns the name of the first axis matching a given type (e.g. `"time"`)
- `getAxisNamesByType(type)` – returns all axis names matching a given type (e.g. all `"space"` axes in order)
- `getAxisNames()` – returns all axis names, in declaration order
- `getTimeAxisName()` / `getHorizontalAxisName()` / `getVerticalAxisName()` / `getDepthAxisName()` – resolve which axis carries the t/x/y/z coordinate (see below)

### GeffDisplayHints

Represents the optional `display_hints` metadata, i.e. which axis a viewer shows horizontally, vertically, as depth and as time. Since it is optional, `GeffMetadata` resolves each spatial coordinate from the following sources, in order:

1. the matching display hint, which names the axis explicitly;
2. a spatial axis named `x`, `y` or `z` (case-insensitive), or one whose name ends in `_x`, `_y`, `_z` (e.g. `cell_x`);
3. the position in the `axes` list, which the spec defines as image dimension order, i.e. slowest to fastest (`z`, `y`, `x`) and therefore counted from the end;
4. the standard name (`x`, `y`, `z`) for datasets that declare no spatial axes at all.

Depth resolves to `null` for datasets that declare spatial axes but no third one, in which case no z property is read or written.

### PropMetadata

Describes a single node or edge property as required by the v1 spec:
- Fields: `identifier`, `dtype`, `varlength`, `unit`, `name`, `description`
- Used to infer data types on write and describe properties on read; any other field found in a manifest entry is preserved as-is (forward compatibility)

## Requirements

- Java 21 or higher
- Maven 3.6 or higher

## Dependencies

- **n5** - N5/Zarr core data model
- **n5-zarr** - Zarr format reader/writer
- **n5-blosc** / **n5-zstandard** - Read-side support for blosc and zstd compressed containers
- **imglib2** - Multi-dimensional array and interval utilities
- **slf4j-api** - Logging facade

## Usage Example

```java
import org.janelia.saalfeldlab.n5.N5Reader;
import org.janelia.saalfeldlab.n5.N5Writer;
import org.janelia.saalfeldlab.n5.zarr.N5ZarrReader;
import org.janelia.saalfeldlab.n5.zarr.N5ZarrWriter;
import org.litt.geff.GeffMetadata;
import org.litt.geff.io.PropertyReader;
import org.litt.geff.io.PropertyWriter;
import org.litt.geff.props.ElementType;
import org.litt.geff.props.GeffProperties;
import org.litt.geff.props.GeffProperty;

// Open a GEFF file. The generic API works on any GEFF file, without an
// application-specific data model.
N5Reader n5 = new N5ZarrReader("input.zarr");

// Metadata: version, axes, display hints, property metadata, ...
GeffMetadata metadata = GeffMetadata.readFromN5(n5, "/");

// All node properties, read lazily as imglib2-backed GeffProperty.
GeffProperties nodes = PropertyReader.loadProperties(n5, ElementType.NODE);
GeffProperties edges = PropertyReader.loadProperties(n5, ElementType.EDGE);

// Inspect the "x" property: it is a scalar DoubleType property, with one
// value per node.
GeffProperty<?> x = nodes.property("x");
System.out.println(x); // GeffProperty<DoubleType>{identifier="x", scalar}
for (int i = 0; i < 3; i++) {
    x.elementIndex().set(i);
    System.out.println(i + ": " + x.values().randomAccess().get());
}
// prints:
//   GeffProperty<DoubleType>{identifier="x", scalar}
//   0: 1.0
//   1: 0.9
//   2: 0.8

// Write the properties to a new file...
try (N5Writer out = new N5ZarrWriter("output.zarr")) {
    PropertyWriter.writeProperties(out, nodes, null, 0, null);
    PropertyWriter.writeProperties(out, edges, null, 0, null);
}
// ... and the metadata last.
GeffMetadata.writeToZarr(metadata, "output.zarr");
```

To load GEFF data into your own classes, use the annotation-based binding framework (see the tutorials in `doc/` for full working examples):

```java
import static org.litt.geff.bind.Construction.buildElements;

import org.litt.geff.bind.Construction.FromId;
import org.litt.geff.bind.Construction.FromProperty;
import org.litt.geff.bind.Construction.NodeConstructor;
import org.litt.geff.props.Maybe;

class Builder {
    @NodeConstructor
    public void addNode(
            @FromId long id,
            @FromProperty("t") int t,
            @FromProperty("x") double x,
            @FromProperty("y") double y,
            @FromProperty("radius") Maybe.MaybeDouble radius,
            @FromProperty("label") String label) {
        // ... create and register your node object here.
        // "radius" is optional: Maybe.MaybeDouble tells whether it is present.
        // "label" is a string property, read as a plain String whatever the
        // on-disk representation (Zarr v3 string dataset, or legacy
        // var-length uint8).
    }
}

// Invoke the constructor method for every node in the file.
buildElements(new Builder(), nodes);
```

## Tutorials

A step-by-step tutorial series is available in `doc/tutorial_00_index.md`, each step backed by a runnable class in `src/test/java/org/litt/geff/tutorial/`.
It covers writing and reading graphs, metadata, axes and display hints, optional and var-length properties, string properties, meshes, and compression/chunking.

## Building

By default the writer stores every dataset uncompressed in a single chunk.
Pass a `Compression` and a chunk size to the write methods to compress and chunk the numeric datasets (see `Tutorial16Compression` for a comparison of the resulting sizes and access patterns).

```bash
mvn clean compile
mvn test
mvn package
```

## Cross-Language Tests

Round-trip tests validate interoperability between geff-java and the Python reference implementation.

**Requirements:**
- [uv](https://docs.astral.sh/uv/) (Python package manager)

**Run tests:**
```bash
mvn package -DskipTests
cd cross-language-tests
uv run run_tests.py
```

The tests create GEFF files with Python, read/write them with Java, and validate the results.

## Data Format

The library writes Zarr v3 containers, in which every group and array carries its own `zarr.json` file, and stores the GEFF metadata in the `geff` key of the attributes of the root `zarr.json`:

```
dataset.zarr/
├── zarr.json                       # Root group: "attributes" > "geff"
│                                   #   (geff_version, directed, axes,
│                                   #    node_props_metadata,
│                                   #    edge_props_metadata,
│                                   #    track_node_props, display_hints, ...)
├── nodes/
│   ├── zarr.json
│   ├── ids/                        # Node IDs [N]
│   └── props/
│       └── <prop_id>/              # <prop_id> from node_props_metadata
│           ├── values/             # Property values [N, ...] (first
│           │                       #  dimension is the element index); for
│           │                       #  var-length properties, offsets and
│           │                       #  shapes [N, ndim+1] instead
│           ├── missing/            # Missing-value mask [N] (optional
│           │                       #  properties only)
│           └── data/               # Flattened values [V] (var-length only)
└── edges/
    ├── zarr.json
    ├── ids/                        # Source/target node ID pairs [N, 2]
    └── props/
        └── <prop_id>/
            └── ...
```

Numeric properties are stored with the dtype prescribed by the manifest (`int8` to `float64`), missing masks as `bool` arrays, and string properties as `data_type: "string"` arrays with the `[vlen-utf8]` codec. Legacy Zarr v2 containers (with `.zgroup` / `.zattrs` files and `uint8` encoded strings) are still read transparently.

## Boolean and string datasets: a hand-written bridge in the N5 layer

> ⚠️ WARNING  ⚠️

The GEFF specification prescribes two Zarr data types that n5-zarr does not support today:

- the `missing` masks of optional properties must be **boolean** arrays   (`data_type: "bool"`);
- string properties must be **Zarr v3 string** arrays, the `vlen-utf8`   string extension (`data_type: "string"` with the `vlen-utf8` codec).

n5-zarr's `ZarrV3DataType` enum knows neither `bool` nor `string`, so such datasets are invisible to it: `getDatasetAttributes()` returns `null`, and nothing can be written through it. Since GEFF *requires* both types, this is not something geff-java can route around.

The first workaround for booleans was proposed by Tobias Pietzsch: write the dataset by hand on top of the n5 `KeyValueAccess`, and on the read side let n5 see it as a plain `uint8` array by rewriting `data_type: "bool"` to `"uint8"` in the array's `zarr.json` before n5 parses it (`IoUtils.installZarrV3BoolAdapter`). Strings follow the same pattern: the writer emits the `zarr.json` and the chunk bytes itself (`ZarrV3Bridge.writeV3StringDataset`, chunk layout: a uint32 element count, then per element a uint32 byte length followed by the UTF-8 bytes, the layout the `vlen-utf8` codec prescribes), and the reader decodes the chunks by hand (`ZarrV3Bridge.loadStringProperty`).

Both writers share one template, `ZarrV3Bridge.writeV3ManualDatasetZarrJson`, which writes the container metadata for a single-chunk, uncompressed, regularly chunked 1D array. This carries two limitations, documented rather than hidden: the hand-written `string` datasets use the plain `[vlen-utf8]` codec chain only, so datasets written by geff-python fail to load in geff-java with an explanatory error; and the hand-written datasets are always single-chunk and uncompressed, regardless of the chunking and compression used for the numeric properties of the same file.

What geff-python actually writes for string properties: the values array is a `data_type: "string"` array whose single codec is `sharding_indexed`, with inner codecs `[vlen-utf8, zstd]`, an index encoded as `[bytes, crc32c]` at the end of the shard file, and a shard that spans the whole first dimension, so each array is a single file (`c/0`). This affects every array of the container, not just strings: ids and numeric properties are sharded too.

The good news is that n5-zarr already reads most of it: sharded `uint64` ids, sharded `float64` numeric values and sharded `bool` missing masks all load correctly through n5-zarr (verified on the reference container). 

The only gap is the string dataset itself, because `ZarrV3Bridge.loadStringProperty` reads chunks by hand and accepts the plain `[vlen-utf8]` chain only. Supporting the geff-python layout would mean: recognizing `sharding_indexed`, parsing the shard index at the end of the shard file, extracting the inner chunks (a shard can hold many), and applying the inner codec chain in reverse order, that is zstd-decompressing before the vlen-utf8 decode. We won't do it for now. Java-GEFF keeps writing plain `[vlen-utf8]` datasets, and reading geff-python-written strings fails with the explanatory error above.

<u>This bridge is meant to be temporary</u>. It lives in `ZarrV3Bridge`, with `IoUtils` and `PropertyReader`/`PropertyWriter` routing to it, and it should be deleted as soon as n5-zarr registers the Zarr v3 `bool` and `string` data types, ideally with support for the `vlen-utf8` codec and sharded reads, at which point geff-java can go back to plain n5 calls for both. Until then, the cross-language test suite (`cross-language-tests/run_tests.py`) keeps the two workarounds honest against geff-python and zarr-python.

The bridge was built by JYT, but for this he relied heavily on Claude's advices, given his limited proficiency in Zarr and N5. Use with care; review with kindness. 

## Technical Information

### Maintainer

* [Ko Sugawara](https://github.com/ksugar/)

### Contributors

* [Ko Sugawara](https://github.com/ksugar/)
* [Jean-Yves Tinevez](https://github.com/tinevez)
* [Tobias Pietzsch](https://github.com/tpietzsch)
* [Caroline Malin-Mayor](https://github.com/cmalinmayor)

### License

* [BSD 2-Clause License](https://opensource.org/license/bsd-2-clause/)

### Contribute Code or Provide Feedback

* You are welcome to submit Pull Requests to this repository.
* Please read the [general advice](https://github.com/live-image-tracking-tools/) for contributing to Live Image Tracking Tools and its projects.
* Developers can also chat publicly on Zulip: https://imagesc.zulipchat.com/#narrow/channel/517314-Live-Image-Tracking-Tools

### Contribute Documentation

* If you would like to contribute to this documentation, feel free to open a pull request. The documentation is written in Markdown format.

## Acknowledgements

* [Geff Python implementation](https://github.com/live-image-tracking-tools/geff) - Reference implementation and specification
* [N5-universe](https://github.com/saalfeldlab/n5) - N5/Zarr I/O libraries used by this implementation
