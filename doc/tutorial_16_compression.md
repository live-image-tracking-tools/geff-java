## Step 16 — Compression and chunking

Every sample of the series so far was laid on disk the same way: one dataset per property, **uncompressed**, with **all its values in a single chunk**. That is a fine default for small graphs, and it is what the writer does when you call `write( n5 )`. For real graphs it is wasteful: uncompressed doubles are large, and a single chunk means the reader decodes the whole array even when it wants one node. This step shows the two knobs that control the layout, passed to the writer: the **chunk size**, and the **compression**. Neither of them changes anything on the read side. The full source is `Tutorial16Compression`.

### The graph

Fifty thousand cells, their positions on a sine track, and the track they belong to. The `track_id` runs of 1,000 identical values are there on purpose: runs compress well, and they make the effect of compression visible on a sample anyone can regenerate.

```java
record Cell( long id, double x, double y, int trackId )
{}

final int numCells = 50_000;
final List< Cell > cells = new ArrayList<>( numCells );
for ( int i = 0; i < numCells; i++ )
{
    cells.add( new Cell( i, 10. * i / numCells, Math.sin( 2. * Math.PI * i / 1_000. ), i / 1_000 ) );
}

GeffPropertyWriter< Cell > writer = new GeffPropertyWriter<>( cells, ElementType.NODE );
writer.id( Cell::id )
        .add( "x", Cell::x )
        .add( "y", Cell::y )
        .add( "track_id", Cell::trackId );
```

### The three variants

We write the same graph three times. First the default, uncompressed and single-chunk; second, compression only; third, compression and chunking:

```java
// 1. What the previous tutorials did.
try (N5Writer n5 = IoUtils.createZarrWriter( rawPath.toString() ))
{
    writer.write( n5 );
    writer.newMetadataBuilder().build().write( n5 );
}

// 2. Compression only.
try (N5Writer n5 = IoUtils.createZarrWriter( gzipPath.toString() ))
{
    writer.write( n5, new GzipCompression(), 0 );
    writer.newMetadataBuilder().build().write( n5 );
}

// 3. Compression and chunking: chunks of 8,192 elements.
try (N5Writer n5 = IoUtils.createZarrWriter( path.toString() ))
{
    writer.write( n5, new GzipCompression(), 8192 );
    writer.newMetadataBuilder().build().write( n5 );
}
```

The writer takes any N5 `Compression`; n5-zarr translates the ones it knows into the Zarr v3 codecs, that is **gzip**, **zlib**, **blosc** or **zstd**. The `chunkSize` argument is given in elements along the **element dimension**, which is the last one in imglib2 convention (the first one in the numpy convention of the Zarr file). A `chunkSize` of 0, the default, means a single chunk.

### What lands on disk

The tutorial prints the size of the three containers:

```
Container sizes:
  raw:            1368 kB
  gzip:           354 kB
  gzip + chunked: 383 kB
```

Gzip divides the size by four. Chunking makes it slightly bigger than the single-chunk variant, and that is honest: each chunk carries its own compressed stream, so the per-chunk dictionaries cannot help each other. The payoff of chunking is not size, it is **random access**: the property datasets are read lazily through n5-imglib2 as cached cell images, so reading one element decodes only the chunk that holds it. On a chunked dataset, fetching the values of one node costs one 8192-element block, not the whole array.

The chunked variant stores one file per chunk per dataset, which the tutorial counts:

```
Chunk files of nodes/props/track_id/values: 7
```

Seven chunks for 50,000 elements: 50000 / 8192 = 6.1, rounded up. The chunk layout and the codecs are recorded in the `zarr.json` of each dataset:

```json
{
  "shape": [50000],
  "chunk_grid": { "name": "regular", "configuration": { "chunk_shape": [8192] } },
  "data_type": "float64",
  "codecs": [
    { "name": "bytes", "configuration": { "endian": "little" } },
    { "name": "gzip", "configuration": { "level": 6 } }
  ]
}
```

Two things to note. First, the default gzip level (6) is what n5-zarr writes; it can be tuned through the `GzipCompression` constructor. Second, and unlike the numeric datasets, the **missing masks and string datasets are not compressed**: they are written by the hand-written Zarr v3 bridge of the README, which always emits a single uncompressed chunk. Compression applies to the numeric properties of the graph only.

For comparison, geff-python writes all its arrays sharded, with inner chunks sized to roughly 8 MiB. geff-java keeps the simple layout by default and offers the chunk size knob above; the two layouts are both valid Zarr v3 and are read interchangeably.

### Reading it back

Nothing changes on the read side. `PropertyReader.loadProperties` opens the datasets through n5-zarr, which reads the `zarr.json`, decompresses the chunks on demand, and hands the same lazy imglib2 arrays as always:

```java
try (N5Reader n5 = IoUtils.openZarrReader( path.toString() ))
{
    GeffProperties nodeProps = PropertyReader.loadProperties( n5, ElementType.NODE );
    nodeProps.elementIndex().set( 42_000 );
    ...
}
```

```
Cell 42000: y = 3.923821602364237E-15, track_id = 42
```

The value of `y` is the sine of 42 full periods, so it is zero to machine precision; the `track_id` is the expected 42.
