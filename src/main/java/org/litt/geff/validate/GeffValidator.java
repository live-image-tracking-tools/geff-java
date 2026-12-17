/*-
 * #%L
 * geff-java
 * %%
 * Copyright (C) 2025 - 2026 Ko Sugawara
 * %%
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 * 
 * 1. Redistributions of source code must retain the above copyright notice,
 *    this list of conditions and the following disclaimer.
 * 2. Redistributions in binary form must reproduce the above copyright notice,
 *    this list of conditions and the following disclaimer in the documentation
 *    and/or other materials provided with the distribution.
 * 
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
 * AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 * IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE
 * ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDERS OR CONTRIBUTORS BE
 * LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR
 * CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF
 * SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS
 * INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN
 * CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE)
 * ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE
 * POSSIBILITY OF SUCH DAMAGE.
 * #L%
 */
package org.litt.geff.validate;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.janelia.saalfeldlab.n5.N5Reader;
import org.litt.geff.GeffAxis;
import org.litt.geff.GeffException;
import org.litt.geff.GeffMetadata;
import org.litt.geff.MeshMetadata;
import org.litt.geff.io.PropertyReader;
import org.litt.geff.props.ElementType;
import org.litt.geff.props.GeffProperties;
import org.litt.geff.props.GeffProperty;

import net.imglib2.Cursor;
import net.imglib2.RandomAccessibleInterval;
import net.imglib2.type.numeric.IntegerType;
import net.imglib2.type.numeric.RealType;

/**
 * Validates a geff graph against the GEFF specification in a single pass:
 * metadata sanity, metadata-vs-data consistency, structural integrity, and
 * the values of the shape properties (sphere, ellipsoid, polygon, mesh).
 * <p>
 * The validator runs the whole battery and collects every violation in a
 * {@link GeffValidationReport} — it does not stop at the first error. Callers
 * that want exception behavior call {@link GeffValidationReport#throwIfInvalid()},
 * which throws a single {@link GeffValidationException} carrying the full
 * report.
 * <p>
 * Entry points take what the caller already has: an in-memory flavor taking
 * the {@link GeffMetadata} and the loaded {@link GeffProperties} (tests, the
 * writer pre-flight), and a file-level convenience taking an
 * {@link N5Reader} that loads and delegates. No logic is duplicated between
 * the two.
 * <p>
 * Metadata consistency (e.g. that the mesh names declared properties) is
 * partly checked by {@link GeffMetadata#validate()}; the validator reports
 * its failures rather than letting them propagate, so that a broken metadata
 * does not prevent the data checks from running.
 *
 * @author Jean-Yves Tinevez
 */
public final class GeffValidator
{

	/**
	 * The number of structural violations reported per category before the
	 * report summarizes the rest, to keep reports readable on badly broken
	 * files.
	 */
	private static final int MAX_STRUCTURAL_ERRORS = 20;

	private GeffValidator()
	{}

	// ------------------------------------------------------------------------
	// Entry points

	/**
	 * Validates a geff graph: the metadata, the node properties and — when
	 * given — the edge properties.
	 *
	 * @param metadata
	 *            the geff metadata of the graph
	 * @param nodes
	 *            the loaded node properties of the graph, e.g. from
	 *            {@link PropertyReader#loadProperties}
	 * @return a report of every violation found; an empty report when the
	 *         graph is valid.
	 */
	public static GeffValidationReport validate( final GeffMetadata metadata, final GeffProperties nodes )
	{
		return validate( metadata, nodes, null );
	}

	/**
	 * Validates a geff graph: the metadata, the node properties and the edge
	 * properties.
	 *
	 * @param metadata
	 *            the geff metadata of the graph
	 * @param nodes
	 *            the loaded node properties of the graph, e.g. from
	 *            {@link PropertyReader#loadProperties}
	 * @param edges
	 *            the loaded edge properties of the graph, or {@code null} for
	 *            a node-only graph
	 * @return a report of every violation found; an empty report when the
	 *         graph is valid.
	 */
	public static GeffValidationReport validate( final GeffMetadata metadata, final GeffProperties nodes, final GeffProperties edges )
	{
		final GeffValidationReport report = new GeffValidationReport();
		// Each phase runs on its own: a failure in one phase does not prevent
		// the later ones from reporting what they can.
		validateMetadataSanity( report, metadata );
		validateMetadataVsData( report, metadata, nodes, edges );
		validateStructure( report, nodes, edges );
		validateShapes( report, metadata, nodes );
		return report;
	}

	/**
	 * Validates the geff container held by an {@link N5Reader}: reads the
	 * metadata, loads the node properties and the edge properties (when
	 * present), and delegates to
	 * {@link #validate(GeffMetadata, GeffProperties, GeffProperties)}.
	 *
	 * @param n5
	 *            the reader open on the geff container
	 * @return a report of every violation found; an empty report when the
	 *         graph is valid.
	 * @throws GeffException
	 *             if the container cannot be read as a geff container at all
	 *             (e.g. no metadata).
	 */
	public static GeffValidationReport validate( final N5Reader n5 ) throws GeffException
	{
		final GeffMetadata metadata = GeffMetadata.readFromN5( n5, "/" );
		final GeffProperties nodes = PropertyReader.loadProperties( n5, ElementType.NODE );
		// A node-only container has no edges group.
		final GeffProperties edges = n5.exists( "/edges" ) ? PropertyReader.loadProperties( n5, ElementType.EDGE ) : null;
		return validate( metadata, nodes, edges );
	}

	// ------------------------------------------------------------------------
	// Phase 1: metadata sanity

	private static void validateMetadataSanity( final GeffValidationReport report, final GeffMetadata metadata )
	{
		try
		{
			metadata.validate();
		}
		catch ( final IllegalArgumentException e )
		{
			report.add( "metadata", e.getMessage() );
		}
	}

	// ------------------------------------------------------------------------
	// Phase 2: metadata-vs-data consistency

	private static void validateMetadataVsData( final GeffValidationReport report, final GeffMetadata metadata, final GeffProperties nodes, final GeffProperties edges )
	{
		/*
		 * Every axis name must name an existing node property: the GEFF
		 * schema requires "The `name` must be an existing attribute on the
		 * nodes".
		 */
		final List< GeffAxis > axes = metadata.getGeffAxes();
		if ( axes != null )
		{
			for ( final GeffAxis axis : axes )
				if ( axis.getName() != null && !nodes.properties().containsKey( axis.getName() ) )
					report.add( "axes", "The axis " + axis.getName() + " does not name an existing node property." );
		}

		// The shape property names are resolved by their own shape checks
		// below, which report resolution failures themselves.
	}

	// ------------------------------------------------------------------------
	// Phase 3: structural integrity

	private static void validateStructure( final GeffValidationReport report, final GeffProperties nodes, final GeffProperties edges )
	{
		/*
		 * The node properties are consistent by construction: the
		 * GeffProperties constructor enforces a shared element count and
		 * unique identifiers. The id property is always present. What is left
		 * to check is the edge structure, which is not constrained by the
		 * constructor.
		 */
		if ( edges == null )
			return;

		// Edge ids must be pairs: [source, target].
		final GeffProperty< ? > id = edges.id();
		if ( id.numDimensions() != 1 || id.values().dimension( 0 ) != 2 )
		{
			report.add( "structure", "The edge ids must be pairs of node ids [source, target], got a property with "
					+ ( id.numDimensions() == 0 ? "scalar values" : id.numDimensions() + " dimensions of length " + id.values().dimension( 0 ) ) + "." );
			return;
		}

		/*
		 * Sources and targets must reference declared node ids. The spec does
		 * not say this explicitly, but a dangling edge id is never useful.
		 */
		final Set< Long > nodeIds = new HashSet<>();
		final GeffProperty< ? > nodeId = nodes.id();
		final long nNodes = nodes.numElements();
		for ( long i = 0; i < nNodes; i++ )
		{
			nodeId.elementIndex().set( i );
			nodeIds.add( Long.valueOf( integerAt( nodeId.values() ) ) );
		}

		final long nEdges = edges.numElements();
		int dangling = 0;
		for ( long i = 0; i < nEdges; i++ )
		{
			edges.elementIndex().set( i );
			final RandomAccessibleInterval< ? > values = id.values();
			final long source = integerAt( values, 0 );
			final long target = integerAt( values, 1 );
			boolean bad = false;
			if ( !nodeIds.contains( Long.valueOf( source ) ) )
			{
				if ( dangling < MAX_STRUCTURAL_ERRORS )
					report.add( "structure", "The edge source " + source + " does not reference a declared node id.", i );
				bad = true;
			}
			if ( !nodeIds.contains( Long.valueOf( target ) ) )
			{
				if ( dangling < MAX_STRUCTURAL_ERRORS )
					report.add( "structure", "The edge target " + target + " does not reference a declared node id.", i );
				bad = true;
			}
			if ( bad )
				dangling++;
		}
		if ( dangling > MAX_STRUCTURAL_ERRORS )
			report.add( "structure", dangling + " more edges reference undeclared node ids." );
	}

	// ------------------------------------------------------------------------
	// Phase 4: shape values

	/**
	 * Validates only the mesh data of a geff graph. This is the targeted
	 * pre-flight check used by the writer facade and by focused mesh tests:
	 * it does not run the rest of the battery.
	 *
	 * @param metadata
	 *            the geff metadata of the graph, carrying the mesh
	 *            specification and the axes
	 * @param properties
	 *            the loaded node properties of the graph
	 * @return a report of every mesh violation found; an empty report when
	 *         the mesh data is valid.
	 */
	public static GeffValidationReport validateMesh( final GeffMetadata metadata, final GeffProperties properties )
	{
		final GeffValidationReport report = new GeffValidationReport();
		validateMesh( report, metadata, properties );
		return report;
	}

	/**
	 * Validates only the mesh data of a geff graph, against the mesh
	 * specification and the number of spatial axes. This is the targeted
	 * pre-flight check used by the writer facade before writing: it does not
	 * run the rest of the battery.
	 *
	 * @param mesh
	 *            the mesh specification, naming the mesh properties
	 * @param numSpatialAxes
	 *            the number of spatial-type axes declared by the graph; must
	 *            be 3 for meshes
	 * @param properties
	 *            the node properties of the graph
	 * @return a report of every mesh violation found; an empty report when
	 *         the mesh data is valid.
	 */
	public static GeffValidationReport validateMesh( final MeshMetadata mesh, final int numSpatialAxes, final GeffProperties properties )
	{
		final GeffValidationReport report = new GeffValidationReport();
		validateMesh( report, mesh, numSpatialAxes, properties );
		return report;
	}

	private static void validateShapes( final GeffValidationReport report, final GeffMetadata metadata, final GeffProperties nodes )
	{
		validateSphere( report, metadata, nodes );
		validateEllipsoid( report, metadata, nodes );
		validatePolygon( report, metadata, nodes );
		validateMesh( report, metadata, nodes );
	}

	private static void validateSphere( final GeffValidationReport report, final GeffMetadata metadata, final GeffProperties nodes )
	{
		final String identifier = metadata.getSphere();
		if ( identifier == null )
			return;

		final GeffProperty< ? > radius = resolveProperty( report, "sphere", identifier, nodes );
		if ( radius == null )
			return;

		if ( !radius.isVarlength() && radius.numDimensions() != 0 )
		{
			report.add( "sphere", "Sphere radius values must be a single scalar per element, got a property with "
					+ radius.numDimensions() + " dimensions." );
			return;
		}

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
					report.add( "sphere", "Sphere radius values must be non-negative.", i );
			}
			else
			{
				final Cursor< ? extends RealType< ? > > cursor = realCursor( values );
				while ( cursor.hasNext() )
				{
					if ( cursor.next().getRealDouble() < 0 )
					{
						report.add( "sphere", "Sphere radius values must be non-negative.", i );
						break;
					}
				}
			}
		}
	}

	/**
	 * Validates the ellipsoid data, mirroring the fixed geff-python semantics
	 * (geff PR #476): per present element the covariance matrix must be a
	 * (d, d) matrix with d the number of spatial axes, finite, symmetric and
	 * positive-definite.
	 */
	private static void validateEllipsoid( final GeffValidationReport report, final GeffMetadata metadata, final GeffProperties nodes )
	{
		final String identifier = metadata.getEllipsoid();
		if ( identifier == null )
			return;

		final String[] spatialAxes = metadata.getAxisNamesByType( GeffAxis.TYPE_SPACE );
		if ( spatialAxes.length == 0 )
		{
			report.add( "ellipsoid", "Must define space axes in order to have ellipsoid data." );
			return;
		}

		final GeffProperty< ? > covariance = resolveProperty( report, "ellipsoid", identifier, nodes );
		if ( covariance == null )
			return;

		final int d = spatialAxes.length;
		final long n = covariance.numElements();
		for ( long i = 0; i < n; i++ )
		{
			covariance.elementIndex().set( i );
			if ( covariance.isMissing() )
				continue;
			final RandomAccessibleInterval< ? > values = covariance.values();
			if ( values.numDimensions() != 2 )
			{
				report.add( "ellipsoid", "Ellipsoid covariance matrix must be a 2D array, got "
						+ values.numDimensions() + " dimensions.", i );
				continue;
			}
			final long d0 = values.dimension( 0 );
			final long d1 = values.dimension( 1 );
			if ( d0 != d1 )
			{
				report.add( "ellipsoid", "Spatial dimensions of covariance matrix must be equal, got (" + d0 + ", " + d1 + ").", i );
				continue;
			}
			if ( d0 != d )
			{
				report.add( "ellipsoid", "The size of the covariance matrix must equal the spatial dim, got " + d0 + " expected " + d + ".", i );
				continue;
			}
			if ( !isFinite( values ) )
			{
				report.add( "ellipsoid", "Ellipsoid covariance matrix must contain finite values.", i );
				continue;
			}

			// Symmetric: a[j][i] == a[i][j] for all j > i.
			final double[][] m = new double[ d ][ d ];
			for ( int r = 0; r < d; r++ )
				for ( int c = 0; c < d; c++ )
					m[ r ][ c ] = realAt( values, r, c ).getRealDouble();
			for ( int r = 0; r < d; r++ )
				for ( int c = r + 1; c < d; c++ )
					if ( m[ r ][ c ] != m[ c ][ r ] )
					{
						report.add( "ellipsoid", "Ellipsoid covariance matrices must be symmetric.", i );
						r = d; // break outer
						break;
					}
			if ( !isPosDef( m ) )
				report.add( "ellipsoid", "Ellipsoid covariance matrices must be positive-definite.", i );
		}
	}

	private static void validatePolygon( final GeffValidationReport report, final GeffMetadata metadata, final GeffProperties nodes )
	{
		final String identifier = metadata.getPolygon();
		if ( identifier == null )
			return;

		final String[] spatialAxes = metadata.getAxisNamesByType( GeffAxis.TYPE_SPACE );
		if ( spatialAxes.length == 0 )
		{
			report.add( "polygon", "Must define space axes in order to have polygon data." );
			return;
		}

		final GeffProperty< ? > polygon = resolveProperty( report, "polygon", identifier, nodes );
		if ( polygon == null )
			return;

		final long n = polygon.numElements();
		for ( long i = 0; i < n; i++ )
		{
			polygon.elementIndex().set( i );
			if ( polygon.isMissing() )
				continue;
			final RandomAccessibleInterval< ? > values = polygon.values();
			if ( values.numDimensions() != 2 )
			{
				report.add( "polygon", "Polygon points must be a 2D array, got " + values.numDimensions() + " dimensions.", i );
				continue;
			}
			if ( values.dimension( 0 ) != spatialAxes.length )
			{
				report.add( "polygon", "Polygon points must have " + spatialAxes.length + " spatial dimensions, got "
						+ values.dimension( 0 ) + ".", i );
				continue;
			}
			if ( values.dimension( 1 ) < 3 )
			{
				report.add( "polygon", "Polygon must have at least 3 points, got " + values.dimension( 1 ) + ".", i );
				continue;
			}
			if ( !isFinite( values ) )
				report.add( "polygon", "Polygon points must be finite, got non-finite values.", i );
		}
	}

	private static void validateMesh( final GeffValidationReport report, final GeffMetadata metadata, final GeffProperties nodes )
	{
		final MeshMetadata mesh = metadata.getMesh();
		if ( mesh == null )
			return;
		validateMesh( report, mesh, metadata.getAxisNamesByType( GeffAxis.TYPE_SPACE ).length, nodes );
	}

	private static void validateMesh( final GeffValidationReport report, final MeshMetadata mesh, final int numSpatialAxes, final GeffProperties nodes )
	{
		if ( mesh == null )
			return;

		if ( numSpatialAxes != 3 )
		{
			report.add( "mesh", "Must define exactly 3 space axes in order to have mesh data, got " + numSpatialAxes + "." );
			return;
		}

		final GeffProperty< ? > vertices = resolveProperty( report, "mesh", mesh.getVertices(), nodes );
		if ( vertices == null )
			return;
		final GeffProperty< ? > triangles = resolveProperty( report, "mesh", mesh.getTriangles(), nodes );
		if ( triangles == null )
			return;
		final GeffProperty< ? > vertexNormals = mesh.getVertexNormals() == null ? null
				: resolveProperty( report, "mesh", mesh.getVertexNormals(), nodes );
		final GeffProperty< ? > triangleNormals = mesh.getTriangleNormals() == null ? null
				: resolveProperty( report, "mesh", mesh.getTriangleNormals(), nodes );

		final long n = vertices.numElements();
		for ( long i = 0; i < n; i++ )
		{
			positionAt( i, vertices, triangles, vertexNormals, triangleNormals );
			final boolean verticesPresent = !vertices.isMissing();
			final boolean trianglesPresent = !triangles.isMissing();
			if ( trianglesPresent != verticesPresent )
				report.add( "mesh", "The triangles property must be " + ( verticesPresent ? "present" : "missing" )
						+ " for this element, like the vertices property it is.", i );
			if ( vertexNormals != null && !vertexNormals.isMissing() != verticesPresent )
				report.add( "mesh", "The vertex_normals property must be " + ( verticesPresent ? "present" : "missing" )
						+ " for this element, like the vertices property it is.", i );
			if ( triangleNormals != null && !triangleNormals.isMissing() != trianglesPresent )
				report.add( "mesh", "The triangle_normals property must be " + ( trianglesPresent ? "present" : "missing" )
						+ " for this element, like the triangles property it is.", i );

			if ( !verticesPresent )
				continue;

			validateVertices( report, i, vertices );
			validateTriangles( report, i, triangles, vertices.values().dimension( 1 ) );
			if ( vertexNormals != null )
				validateNormals( report, i, vertexNormals, vertices, "vertex" );
			if ( triangleNormals != null )
				validateNormals( report, i, triangleNormals, triangles, "triangle" );
		}
	}

	private static void validateVertices( final GeffValidationReport report, final long i, final GeffProperty< ? > vertices )
	{
		final RandomAccessibleInterval< ? > values = vertices.values();
		if ( values.dimension( 0 ) != 3 )
		{
			report.add( "mesh", "Mesh vertices must be a 2D array with 3 columns, got " + values.dimension( 0 ) + " columns.", i );
			return;
		}
		if ( values.dimension( 1 ) < 3 )
		{
			report.add( "mesh", "Mesh must have at least 3 vertices, got " + values.dimension( 1 ) + ".", i );
			return;
		}
		if ( !isFinite( values ) )
			report.add( "mesh", "Mesh vertices must be finite, got non-finite values.", i );
	}

	private static void validateTriangles( final GeffValidationReport report, final long i, final GeffProperty< ? > triangles, final long numVertices )
	{
		final RandomAccessibleInterval< ? > values = triangles.values();
		if ( values.dimension( 0 ) != 3 )
		{
			report.add( "mesh", "Mesh triangles must be a 2D array with 3 columns, got " + values.dimension( 0 ) + " columns.", i );
			return;
		}
		if ( values.dimension( 1 ) < 1 )
		{
			report.add( "mesh", "Mesh must have at least 1 triangle, got 0.", i );
			return;
		}
		if ( !( triangles.type() instanceof IntegerType ) )
		{
			report.add( "mesh", "Mesh triangle indices must be integers, got "
					+ triangles.type().getClass().getSimpleName() + ".", i );
			return;
		}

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
			{
				report.add( "mesh", "Mesh triangle indices must be in the range [0, " + numVertices + ").", i );
				return;
			}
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
			{
				report.add( "mesh", "Mesh triangles must reference 3 distinct vertices.", i );
				return;
			}
		}
	}

	private static void validateNormals(
			final GeffValidationReport report,
			final long i,
			final GeffProperty< ? > normals,
			final GeffProperty< ? > reference,
			final String kind )
	{
		final RandomAccessibleInterval< ? > nValues = normals.values();
		final RandomAccessibleInterval< ? > rValues = reference.values();
		if ( nValues.dimension( 0 ) != rValues.dimension( 0 ) || nValues.dimension( 1 ) != rValues.dimension( 1 ) )
		{
			report.add( "mesh", "Mesh " + kind + " normals must have the same shape as the " + kind
					+ "s, got (" + nValues.dimension( 0 ) + ", " + nValues.dimension( 1 ) + ") vs ("
					+ rValues.dimension( 0 ) + ", " + rValues.dimension( 1 ) + ").", i );
			return;
		}
		if ( !isFinite( nValues ) )
			report.add( "mesh", "Mesh " + kind + " normals must be finite, got non-finite values.", i );
	}

	// ------------------------------------------------------------------------
	// Helpers

	/**
	 * Resolves a property identifier from the metadata to a property of the
	 * loaded graph. Reports an error and returns {@code null} when the
	 * identifier is set in the metadata but does not resolve; returns
	 * {@code null} without an error when the identifier is not set.
	 */
	private static GeffProperty< ? > resolveProperty( final GeffValidationReport report, final String check, final String identifier, final GeffProperties properties )
	{
		if ( identifier == null || identifier.isEmpty() )
			return null;
		final GeffProperty< ? > property = properties.properties().get( identifier );
		if ( property == null )
			report.add( check, "The " + check + " property " + identifier + " is not present in the loaded node properties." );
		return property;
	}

	private static long integerAt( final RandomAccessibleInterval< ? > values, final long... position )
	{
		return ( ( IntegerType< ? > ) values.randomAccess().setPositionAndGet( position ) ).getIntegerLong();
	}

	private static long integerAt( final RandomAccessibleInterval< ? > values )
	{
		return ( ( IntegerType< ? > ) values.randomAccess().get() ).getIntegerLong();
	}

	private static RealType< ? > realAt( final RandomAccessibleInterval< ? > values, final long... position )
	{
		return ( RealType< ? > ) values.randomAccess().setPositionAndGet( position );
	}

	@SuppressWarnings( "unchecked" )
	private static Cursor< RealType< ? > > realCursor( final RandomAccessibleInterval< ? > values )
	{
		return ( Cursor< RealType< ? > > ) values.cursor();
	}

	private static void positionAt( final long i, final GeffProperty< ? >... properties )
	{
		for ( final GeffProperty< ? > property : properties )
			if ( property != null )
				property.elementIndex().set( i );
	}

	private static boolean isFinite( final RandomAccessibleInterval< ? > values )
	{
		final Cursor< ? extends RealType< ? > > cursor = realCursor( values );
		while ( cursor.hasNext() )
		{
			if ( !Double.isFinite( cursor.next().getRealDouble() ) )
				return false;
		}
		return true;
	}

	/**
	 * Cholesky decomposition test for symmetric positive-definiteness:
	 * returns {@code true} if all leading principal minors are positive.
	 * The matrix must be symmetric and square.
	 */
	private static boolean isPosDef( final double[][] m )
	{
		final int n = m.length;
		final double[][] l = new double[ n ][ n ];
		for ( int i = 0; i < n; i++ )
		{
			for ( int j = 0; j <= i; j++ )
			{
				double sum = m[ i ][ j ];
				for ( int k = 0; k < j; k++ )
					sum -= l[ i ][ k ] * l[ j ][ k ];
				if ( i == j )
				{
					if ( sum <= 0. )
						return false;
					l[ i ][ i ] = Math.sqrt( sum );
				}
				else
				{
					l[ i ][ j ] = sum / l[ j ][ j ];
				}
			}
		}
		return true;
	}
}
