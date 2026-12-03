package org.litt.geff.validate;

import org.litt.geff.GeffAxis;
import org.litt.geff.GeffMetadata;
import org.litt.geff.MeshMetadata;
import org.litt.geff.props.GeffProperties;
import org.litt.geff.props.GeffProperty;

import net.imglib2.Cursor;
import net.imglib2.RandomAccessibleInterval;
import net.imglib2.type.numeric.IntegerType;
import net.imglib2.type.numeric.RealType;

/**
 * Validates the data of a loaded geff graph against the shape rules of the GEFF
 * specification. This mirrors what the geff-python implementation checks in its
 * {@code validate} package.
 * <p>
 * Metadata consistency (e.g. that the mesh names declared properties) is
 * checked by {@link GeffMetadata#validate()}; this class checks the actual
 * property values. All checks throw an {@link IllegalArgumentException} with a
 * message naming the offending element.
 * <p>
 * The ellipsoid property is deliberately not validated for now: the reference
 * implementation (geff-python) has a dimension-check quirk that rejects 3D
 * covariance matrices of shape (N, 3, 3), which we do not want to reproduce
 * until it is clarified upstream.
 */
public final class GeffValidator
{

	private GeffValidator()
	{}

	/**
	 * Validates the mesh data of a loaded geff graph, following the checks of
	 * the geff mesh specification:
	 * <ul>
	 * <li>the graph must declare exactly 3 spatial axes;</li>
	 * <li>the mesh properties referenced by the mesh metadata must be present
	 * in the loaded properties, either as var-length or as fixed-length
	 * properties (both storage modes present the same per-element view);</li>
	 * <li>the triangles, vertex normals and triangle normals properties must be
	 * missing for exactly the elements for which the vertices property is
	 * missing (the vertices missing mask is the canonical one);</li>
	 * <li>per present element: vertices must be a (V, 3) array with V &ge; 3
	 * and finite values; triangles must be a (T, 3) array of integer indices
	 * with T &ge; 1, all indices in {@code [0, V)}, and the 3 indices of each
	 * triangle must be distinct; vertex normals must have the shape of vertices
	 * and be finite; triangle normals must have shape (T, 3) and be
	 * finite.</li>
	 * </ul>
	 *
	 * @param metadata
	 *            the geff metadata of the graph, carrying the mesh
	 *            specification
	 * @param properties
	 *            the loaded node properties of the graph, e.g. from
	 *            {@link org.litt.geff.io.IoUtils#loadProperties}
	 * @throws IllegalArgumentException
	 *             if a check fails.
	 */
	public static void validateMesh( final GeffMetadata metadata, final GeffProperties properties )
	{
		validateMesh( metadata.getMesh(), metadata.getAxisNamesByType( GeffAxis.TYPE_SPACE ).length, properties );
	}

	/**
	 * Validates the mesh data of a geff graph, given the mesh specification
	 * and the number of spatial axes. This is the lower-level flavor of
	 * {@link #validateMesh(GeffMetadata, GeffProperties)}, for callers that
	 * check a graph without a {@link GeffMetadata} — e.g. the writer facade
	 * before writing.
	 *
	 * @param mesh
	 *            the mesh specification, naming the mesh properties
	 * @param numSpatialAxes
	 *            the number of spatial-type axes declared by the graph; must
	 *            be 3 for meshes
	 * @param properties
	 *            the node properties of the graph
	 * @throws IllegalArgumentException
	 *             if a check fails.
	 */
	public static void validateMesh( final MeshMetadata mesh, final int numSpatialAxes, final GeffProperties properties )
	{
		if ( mesh == null )
			return;

		/*
		 * Exactly 3 spatial axes. Meshes define 3D shapes (see the mesh
		 * specification); the columns of the vertices and normals arrays follow
		 * them.
		 */
		if ( numSpatialAxes != 3 )
			throw new IllegalArgumentException( "Must define exactly 3 space axes in order to have mesh data, got " + numSpatialAxes );

		final GeffProperty< ? > vertices = requireProperty( properties, "mesh vertices", mesh.getVertices() );
		final GeffProperty< ? > triangles = requireProperty( properties, "mesh triangles", mesh.getTriangles() );
		final GeffProperty< ? > vertexNormals = mesh.getVertexNormals() == null
				? null
				: requireProperty( properties, "mesh vertex_normals", mesh.getVertexNormals() );
		final GeffProperty< ? > triangleNormals = mesh.getTriangleNormals() == null
				? null
				: requireProperty( properties, "mesh triangle_normals", mesh.getTriangleNormals() );

		/*
		 * The mesh properties may be stored either as var-length or as
		 * fixed-length properties: both present the same per-element view of
		 * their values, with the coordinate columns in dimension 0 and the
		 * vertices (or triangles) in dimension 1. The checks below work for
		 * both, and geff-python does not distinguish the two storage modes
		 * either.
		 *
		 * The vertices missing mask is the canonical one: the triangles and
		 * vertex normals properties must be missing for exactly the elements
		 * for which the vertices are, and the triangle normals for exactly the
		 * elements for which the triangles are.
		 */
		final long n = vertices.numElements();
		for ( long i = 0; i < n; i++ )
		{
			positionAt( i, vertices, triangles, vertexNormals, triangleNormals );
			final boolean verticesPresent = !vertices.isMissing();
			final boolean trianglesPresent = !triangles.isMissing();
			checkSamePresence( i, "triangles", trianglesPresent, "vertices", verticesPresent );
			if ( vertexNormals != null )
				checkSamePresence( i, "vertex_normals", !vertexNormals.isMissing(), "vertices", verticesPresent );
			if ( triangleNormals != null )
				checkSamePresence( i, "triangle_normals", !triangleNormals.isMissing(), "triangles", trianglesPresent );

			if ( !verticesPresent )
				continue;

			validateVertices( i, vertices );
			validateTriangles( i, triangles, numVertices( vertices ) );
			if ( vertexNormals != null )
				validateNormals( i, vertexNormals, vertices, "vertex" );
			if ( triangleNormals != null )
				validateNormals( i, triangleNormals, triangles, "triangle" );
		}
	}

	/**
	 * Validates the sphere data of a loaded geff graph, mirroring geff-python's
	 * {@code validate_sphere}: the radius property must hold a single scalar
	 * per element (for a fixed-length property), and radii must be
	 * non-negative. Missing radii are skipped.
	 *
	 * @param metadata
	 *            the geff metadata of the graph, carrying the {@code sphere}
	 *            specification
	 * @param properties
	 *            the loaded node properties of the graph, e.g. from
	 *            {@link org.litt.geff.io.IoUtils#loadProperties}
	 * @throws IllegalArgumentException
	 *             if a check fails.
	 */
	public static void validateSphere( final GeffMetadata metadata, final GeffProperties properties )
	{
		final String identifier = metadata.getSphere();
		if ( identifier == null )
			return;

		final GeffProperty< ? > radius = requireProperty( properties, "sphere", identifier );
		if ( !radius.isVarlength() && radius.numDimensions() != 0 )
			throw new IllegalArgumentException( "Sphere radius values must be a single scalar per element, got a property with " + radius.numDimensions() + " dimensions." );

		final long n = radius.numElements();
		for ( long i = 0; i < n; i++ )
		{
			radius.elementIndex().set( i );
			if ( radius.isMissing() )
				continue;
			final RandomAccessibleInterval< ? > values = radius.values();
			if ( values.numDimensions() == 0 )
			{
				// imglib2 cursors do not support 0-dim intervals.
				if ( realAt( values ).getRealDouble() < 0 )
					throw new IllegalArgumentException( "Sphere radius values must be non-negative at element index " + i );
			}
			else
			{
				final Cursor< ? extends RealType< ? > > cursor = realCursor( values );
				while ( cursor.hasNext() )
				{
					if ( cursor.next().getRealDouble() < 0 )
						throw new IllegalArgumentException( "Sphere radius values must be non-negative at element index " + i );
				}
			}
		}
	}

	/**
	 * Validates the polygon data of a loaded geff graph, mirroring
	 * geff-python's {@code validate_polygon}: the graph must declare at least
	 * one spatial axis, and per present element the points must be a 2D array
	 * whose column count matches the number of spatial axes, with at least 3
	 * points and finite values. Missing entries are skipped.
	 *
	 * @param metadata
	 *            the geff metadata of the graph, carrying the {@code polygon}
	 *            specification
	 * @param properties
	 *            the loaded node properties of the graph, e.g. from
	 *            {@link org.litt.geff.io.IoUtils#loadProperties}
	 * @throws IllegalArgumentException
	 *             if a check fails.
	 */
	public static void validatePolygon( final GeffMetadata metadata, final GeffProperties properties )
	{
		final String identifier = metadata.getPolygon();
		if ( identifier == null )
			return;

		final String[] spatialAxes = metadata.getAxisNamesByType( GeffAxis.TYPE_SPACE );
		if ( spatialAxes.length == 0 )
			throw new IllegalArgumentException( "Must define space axes in order to have polygon data." );

		final GeffProperty< ? > polygon = requireProperty( properties, "polygon", identifier );
		final long n = polygon.numElements();
		for ( long i = 0; i < n; i++ )
		{
			polygon.elementIndex().set( i );
			if ( polygon.isMissing() )
				continue;
			final RandomAccessibleInterval< ? > values = polygon.values();
			if ( values.numDimensions() != 2 )
				throw new IllegalArgumentException( "Polygon points must be a 2D array, got " + values.numDimensions() + " dimensions at element index " + i );
			if ( values.dimension( 0 ) != spatialAxes.length )
				throw new IllegalArgumentException( "Polygon points must have " + spatialAxes.length + " spatial dimensions, got "
						+ values.dimension( 0 ) + " at element index " + i );
			if ( values.dimension( 1 ) < 3 )
				throw new IllegalArgumentException( "Polygon must have at least 3 points, got " + values.dimension( 1 ) + " at element index " + i );
			checkFinite( values, "Polygon points", i );
		}
	}

	private static GeffProperty< ? > requireProperty( final GeffProperties properties, final String role, final String identifier )
	{
		final GeffProperty< ? > property = properties.properties().get( identifier );
		if ( property == null )
			throw new IllegalArgumentException( "The " + role + " property " + identifier + " is not present in the loaded properties." );
		return property;
	}

	private static void positionAt( final long i, final GeffProperty< ? >... properties )
	{
		for ( final GeffProperty< ? > property : properties )
			if ( property != null )
				property.elementIndex().set( i );
	}

	private static void checkSamePresence(
			final long i,
			final String name,
			final boolean present,
			final String refName,
			final boolean refPresent )
	{
		if ( present != refPresent )
			throw new IllegalArgumentException( "The " + name + " property must be "
					+ ( refPresent ? "present" : "missing" ) + " for element " + i
					+ ", like the " + refName + " property it is." );
	}

	private static long numVertices( final GeffProperty< ? > vertices )
	{
		return vertices.values().dimension( 1 );
	}

	private static void validateVertices( final long i, final GeffProperty< ? > vertices )
	{
		final RandomAccessibleInterval< ? > values = vertices.values();
		if ( values.dimension( 0 ) != 3 )
			throw new IllegalArgumentException( "Mesh vertices must be a 2D array with 3 columns, got " + values.dimension( 0 ) + " columns at element index " + i );
		if ( values.dimension( 1 ) < 3 )
			throw new IllegalArgumentException( "Mesh must have at least 3 vertices, got " + values.dimension( 1 ) + " at element index " + i );
		checkFinite( values, "Mesh vertices", i );
	}

	private static void validateTriangles( final long i, final GeffProperty< ? > triangles, final long numVertices )
	{
		final RandomAccessibleInterval< ? > values = triangles.values();
		if ( values.dimension( 0 ) != 3 )
			throw new IllegalArgumentException( "Mesh triangles must be a 2D array with 3 columns, got " + values.dimension( 0 ) + " columns at element index " + i );
		if ( values.dimension( 1 ) < 1 )
			throw new IllegalArgumentException( "Mesh must have at least 1 triangle, got 0 at element index " + i );
		if ( !( triangles.type() instanceof IntegerType ) )
			throw new IllegalArgumentException( "Mesh triangle indices must be integers, got " + triangles.type().getClass().getSimpleName() + " at element index " + i );

		/*
		 * Index bounds. The triangle indices may be stored with signed
		 * integer types (the mesh specification mandates int64), so negative
		 * values are possible in a corrupt file: check the full range, not
		 * only the upper bound.
		 */
		final Cursor< ? extends RealType< ? > > cursor = realCursor( values );
		while ( cursor.hasNext() )
		{
			final double index = cursor.next().getRealDouble();
			if ( index < 0 || index >= numVertices )
				throw new IllegalArgumentException( "Mesh triangle indices must be in the range [0, " + numVertices + ") at element index " + i );
		}

		/*
		 * Degenerate triangles: the 3 indices of each triangle must be
		 * distinct.
		 */
		for ( long t = 0; t < values.dimension( 1 ); t++ )
		{
			final long a = ( long ) realAt( values, 0, t ).getRealDouble();
			final long b = ( long ) realAt( values, 1, t ).getRealDouble();
			final long c = ( long ) realAt( values, 2, t ).getRealDouble();
			if ( a == b || b == c || a == c )
				throw new IllegalArgumentException( "Mesh triangles must reference 3 distinct vertices at element index " + i );
		}
	}

	private static void validateNormals(
			final long i,
			final GeffProperty< ? > normals,
			final GeffProperty< ? > reference,
			final String kind )
	{
		final RandomAccessibleInterval< ? > nValues = normals.values();
		final RandomAccessibleInterval< ? > rValues = reference.values();
		if ( nValues.dimension( 0 ) != rValues.dimension( 0 ) || nValues.dimension( 1 ) != rValues.dimension( 1 ) )
			throw new IllegalArgumentException( "Mesh " + kind + " normals must have the same shape as the " + kind
					+ "s, got (" + nValues.dimension( 0 ) + ", " + nValues.dimension( 1 ) + ") vs ("
					+ rValues.dimension( 0 ) + ", " + rValues.dimension( 1 ) + ") at element index " + i );
		checkFinite( nValues, "Mesh " + kind + " normals", i );
	}

	private static void checkFinite( final RandomAccessibleInterval< ? > values, final String what, final long i )
	{
		final Cursor< ? extends RealType< ? > > cursor = realCursor( values );
		while ( cursor.hasNext() )
		{
			if ( !Double.isFinite( cursor.next().getRealDouble() ) )
				throw new IllegalArgumentException( what + " must be finite, got non-finite values at element index " + i );
		}
	}

	@SuppressWarnings( "unchecked" )
	private static Cursor< RealType< ? > > realCursor( final RandomAccessibleInterval< ? > values )
	{
		return ( Cursor< RealType< ? > > ) values.cursor();
	}

	private static RealType< ? > realAt( final RandomAccessibleInterval< ? > values, final long... position )
	{
		return ( RealType< ? > ) values.randomAccess().setPositionAndGet( position );
	}
}
