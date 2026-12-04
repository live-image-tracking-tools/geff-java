## Step 7 — Adding metadata to a property

Every property of a graph is described in the manifest, the `node_props_metadata` (or `edge_props_metadata`) section of the metadata. So far, this manifest was the one the writer derived by itself: each registered property appears with its identifier, its dtype, and its var-length flag, and nothing else. But a manifest entry, the `PropMetadata`, carries more:

- **`unit`**: the unit the property values are expressed in, e.g. `micrometer` for a position, `square micrometer` for an area. This is what tells a consumer how to interpret the numbers, and what keeps them consistent with the units of the spatial axes.
- **`name`**: an optional human-friendly name, for display in a viewer or a table.
- **`description`**: an optional longer description of what the property measures and how.
- **`unknown attributes`**: any other key stored in the entry. This is the forward-compatibility hatch: fields introduced by a newer version of the specification survive a round trip through Java-GEFF, and you can store your own.

The full source is `Tutorial07PropertyMetadata`. We will write a graph of cells carrying two measured features, and complete their manifest entries.

### The enrichment pattern

The writer already knows everything *technical* about the manifest: the identifier, the dtype (derived from the accessor type, or the one given as an extra argument to `add()`), and the var-length flag (step 5). Do not rebuild what it knows; build the metadata from the writer, then complete the human part on the manifest entries, which are mutable:

```java
GeffMetadata metadata = writer.newMetadataBuilder().build();
Map< String, PropMetadata > manifest = metadata.getNodePropsMetadata();
manifest.get( "x" ).setUnit( GeffAxis.UNIT_MICROMETER );
manifest.get( "y" ).setUnit( GeffAxis.UNIT_MICROMETER );
manifest.get( "area" ).setUnit( "square micrometer" );
manifest.get( "area" ).setName( "Cell area" );
manifest.get( "area" ).setDescription(
        "Projected area of the cell segmentation, measured on the raw image." );
manifest.get( "speed" ).setUnit( "micrometer per minute" );
manifest.get( "speed" ).setName( "Mean speed" );
manifest.get( "speed" ).setDescription(
        "Mean velocity over the last frame interval, computed with a 3-frame window." );
```

The `unknown attributes` are plain entries in the same JSON object, next to the known fields:

```java
manifest.get( "area" ).getUnknownAttributes().put( "segmentation_method", "cellpose" );
```

Then write everything as usual — `writer.write( n5 )` then `metadata.write( n5 )`.

> **Do not set the manifest by hand.** The builder also offers `.nodeProps( map )` and `.nodeProp( pm )`, which set or add manifest entries wholesale. Using them after `newMetadataBuilder()` is fine, but building the entries from scratch means restating the dtype and var-length flag by hand, duplicating exactly the knowledge the writer already has, with the risk of the two drifting apart. The mutation pattern above is the one to prefer.

### What lands on disk

The manifest entries in the `geff` attribute, with the fields you set and the nulls omitted:

```json
{
  "geff_version": "1.3",
  "directed": true,
  "node_props_metadata": {
    "x":     { "identifier": "x",     "dtype": "float64", "varlength": false, "unit": "micrometer" },
    "y":     { "identifier": "y",     "dtype": "float64", "varlength": false, "unit": "micrometer" },
    "area":  { "identifier": "area",  "dtype": "float64", "varlength": false, "unit": "square micrometer",
               "name": "Cell area", "description": "Projected area of the cell segmentation, measured on the raw image.",
               "segmentation_method": "cellpose" },
    "speed": { "identifier": "speed", "dtype": "float64", "varlength": false, "unit": "micrometer per minute",
               "name": "Mean speed", "description": "Mean velocity over the last frame interval, computed with a 3-frame window." }
  },
  "edge_props_metadata": {}
}
```

Note that the unknown attribute `segmentation_method` is stored as a sibling of the known fields, exactly as a future version of the specification would store a new field.

### The free-form `extra` object

The manifest metadata covers one property at a time. The graph-level metadata has its own free-form hatch: the `extra` object, a dictionary of application-specific keys and values that the core specification does not reserve. It is set on the builder, with anything you like; a typical use is recording the provenance of the acquisition:

```java
final GeffMetadata metadata = writer.newMetadataBuilder()
        .extra( Map.of(
                "experiment", "test plate 42",
                "microscope", "Nikon Ti2, 60x NA 1.4",
                "acquisition_date", "2026-12-04" ) )
        .build();
```

Anything you put there survives the round trip untouched, and consumers that do not know about it simply ignore it. It lands in the `geff` attribute as a sibling of the reserved fields:

```json
{
  "geff_version": "1.3",
  "directed": true,
  "node_props_metadata": { ... },
  "edge_props_metadata": {},
  "extra": {
    "experiment": "test plate 42",
    "microscope": "Nikon Ti2, 60x NA 1.4",
    "acquisition_date": "2026-12-04"
  }
}
```

### Reading back

The manifest comes back with the metadata, and the unknown attributes are routed to `getUnknownAttributes()`:

```java
GeffMetadata readMetadata = GeffMetadata.readFromZarr( path.toString() );
Map< String, PropMetadata > readManifest = readMetadata.getNodePropsMetadata();
System.out.println( "Property manifest:" );
for ( final PropMetadata pm : readManifest.values() )
{
    System.out.println( " - " + pm.getIdentifier() + ":" );
    System.out.println( "     - dtype: " + pm.getDtype() );
    System.out.println( "     - varlength? " + pm.getVarlength() );
    System.out.println( "     - unit: " + pm.getUnit() );
    System.out.println( "     - name: " + pm.getName() );
    System.out.println( "     - description: " + pm.getDescription() );
    System.out.println( "     - unknown attributes: " + pm.getUnknownAttributes() );
}
```

Running it prints:

```
Property manifest:
 - x:
     - dtype: float64
     - varlength? false
     - unit: micrometer
     - name: null
     - description: null
     - unknown attributes: {}
 - y:
     - dtype: float64
     - varlength? false
     - unit: micrometer
     - name: null
     - description: null
     - unknown attributes: {}
 - area:
     - dtype: float64
     - varlength? false
     - unit: square micrometer
     - name: Cell area
     - description: Projected area of the cell segmentation, measured on the raw image.
     - unknown attributes: {segmentation_method=cellpose}
 - speed:
     - dtype: float64
     - varlength? false
     - unit: micrometer per minute
     - name: Mean speed
     - description: Mean velocity over the last frame interval, computed with a 3-frame window.
     - unknown attributes: {}
```

The manifest metadata changes how a consumer *interprets* them, not how they are stored:

```java
final GeffProperties nodeProps = PropertyReader.loadProperties( n5, ElementType.NODE );
nodeProps.elementIndex().set( 0 );
final GeffProperty< DoubleType > area =
        ( GeffProperty< DoubleType > ) nodeProps.properties().get( "area" );
System.out.println( "Area of the first cell: " + area.getAt().get()
        + " " + readManifest.get( "area" ).getUnit() );
```

```
Extra metadata: {microscope=Nikon Ti2, 60x NA 1.4, experiment=test plate 42, acquisition_date=2026-12-04}
Area of the first cell: 42.7 square micrometer
```
