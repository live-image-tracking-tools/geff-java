# Java-GEFF tutorials

This directory holds the **geff-java tutorial series**, in two halves:

- **Steps 1 to 10, the writing side.** How to save your own data model as a GEFF file, from the simplest possible graph to advanced structures such as meshes and nested geff files.
- **Steps 11 to 14, the reading side.** How to read GEFF files back: the `GeffProperty` abstraction, the `Suppliers`, the `GeffProperties` collection, and the bind framework that constructs your objects from a file.
- **Steps 15 and up, back to the writing side**, for the shapes the first half left out and for writing performance.

Each step is a runnable class in `src/test/java/org/litt/geff/tutorial/` and a markdown file in this directory.

## The writing side

| Step | Tutorial | Sample produced | What you learn |
|------|----------|-----------------|----------------|
| 1 | `Tutorial01MinimalGraph` | `minimal.zarr` | The smallest possible graph: nodes with two scalar properties, the writer, the metadata. |
| 2 | `Tutorial02Edges` | `edges.zarr` | Edges and their properties; directed vs undirected. |
| 3 | `Tutorial03Sphere` | `spheres.zarr` | The sphere shape: a node property that encodes the shape, tagged in the metadata. |
| 4 | `Tutorial04MissingValues` | `spheres-missing.zarr` | Optional properties: the `missing` mask, null accessors, and what it means for the manifest. |
| 5 | `Tutorial05VarLength` | `polygons.zarr` | Variable-length properties: array accessors, per-element shapes, the `polygon` shape. |
| 6 | `Tutorial06Axes` | `time-lapse.zarr` | Axes metadata: naming the spatio-temporal properties, units, scales, and validating a graph against its axes. |
| 7 | `Tutorial07PropertyMetadata` | `prop-metadata.zarr` | Property metadata beyond the dtype: units, names, descriptions for the manifest. |
| 8 | `Tutorial08Meshes` | `meshes.zarr` | The mesh shape: vertices, triangles, optional normals, mesh validation. |
| 9 | `Tutorial09RelatedObjects` | `related-objects.zarr` | Linking the graph to its segmentation and images: `seg_id`, `related_objects`, and the path conventions. |
| 10 | `Tutorial10Geffception` | `geffception.zarr` | Nested geff files: the tracking structure with core, tracklet and lineage graphs. |
| 15 | `Tutorial15Ellipsoid` | `ellipsoids.zarr` (+ `ellipsoids-corrupt.zarr`) | The ellipsoid shape: a fixed-length (d, d) covariance matrix property, tagged in the metadata. Introduces `GeffValidator`: its entry points, the report it returns, and aggregated error reporting. |
| 16 | `Tutorial16Compression` | `compressed.zarr` | Compression and chunking: the two writer knobs that control how property datasets are laid on disk (`GzipCompression`, chunk sizes), what lands on disk, and that nothing changes on the read side. |

## The reading side

| Step | Tutorial | What you learn |
|------|----------|----------------|
| 11 | `Tutorial11ReadingProperties` | The `GeffProperty` abstraction: what a property is on disk (the `values`, `missing` and `data` arrays), lazy reading through n5-imglib2, per-element dimensionality, iterating elements, and the `convert()` decorator. |
| 12 | `Tutorial12VarLengthAndSuppliers` | Var-length and optional properties from the reading side, and the `Suppliers`: plain functional interfaces that read the current element, with `Maybe`/`Optional` flavors that gate on the missing mask. Strings, written and read as spec-compliant Zarr `string` datasets (`vlen-utf8`). |
| 13 | `Tutorial13LoadingProperties` | The true-reader idiom: `GeffProperties.loadProperties` loads all the properties of an element type in one call, with a shared element index; retrieving by identifier, nested geff groups via the related objects, and the `put()` escape hatch. |
| 14 | `Tutorial14BindFramework` | The bind framework: describe your element type with a builder annotated `@NodeConstructor`/`@FromProperty`/`@FromId`, and the framework constructs your objects from the file, converting types automatically; `ElementCreator` to drive the loop yourself. |

### The samples the reading steps need

The reading tutorials **read** the zarr files that the writing tutorials **write**; they do not recreate them. The `samples/` directory is generated, not committed to the repository: it is populated by running the writing tutorials. To run steps 11 to 14, first run the tutorials that create the samples they need:

| Reading step | Needs | Created by |
|--------------|-------|------------|
| 11 | `minimal.zarr`, `spheres-missing.zarr` | steps 1 and 4 |
| 12 | `meshes.zarr`, `minimal.zarr`, `spheres-missing.zarr` | steps 8, 1 and 4 |
| 13 | `spheres-missing.zarr`, `geffception.zarr` | steps 4 and 10 |
| 14 | `spheres-missing.zarr`, `geffception.zarr`, `labels.zarr` | steps 4, 10 and 12 |

(`labels.zarr` is written by step 12 itself, as part of its strings section.)
