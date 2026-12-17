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
package org.litt.geff.tutorial;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

import org.apache.commons.io.FileUtils;
import org.janelia.saalfeldlab.n5.N5Reader;
import org.janelia.saalfeldlab.n5.N5Writer;
import org.litt.geff.GeffAxis;
import org.litt.geff.GeffException;
import org.litt.geff.GeffMetadata;
import org.litt.geff.MeshMetadata;
import org.litt.geff.io.GeffPropertyWriter;
import org.litt.geff.io.IoUtils;
import org.litt.geff.io.PropertyReader;
import org.litt.geff.props.ElementType;
import org.litt.geff.props.GeffProperties;
import org.litt.geff.props.GeffProperty;

import net.imglib2.type.numeric.integer.LongType;
import net.imglib2.type.numeric.real.FloatType;

/**
 * Tutorial step 8: meshes, or how to store a whole triangulated surface per
 * node.
 * <p>
 * A mesh is the most complex shape GEFF knows: each node can carry a set of 3D
 * vertices (relative to the node position given by the spatial axes) and the
 * list of triangles that connect them, plus optional normals. All of this is
 * stored as var-length properties (step 5), tagged in the metadata by the mesh
 * specification, and interpreted along the spatial axes (step 6). The
 * {@code GeffPropertyWriter.addMesh} facade registers the mesh properties with
 * the right dtypes and shapes, and validates the mesh data before writing — a
 * mesh that violates the specification fails the write, before anything lands
 * on disk.
 */
public class Tutorial08Meshes
{

	/**
	 * A cell with its centroid in 3D, and its surface mesh. The mesh vertices
	 * are <em>relative</em> to the cell centroid: they are offsets from
	 * {@code (x, y, z)}, expressed in the unit of the spatial axes. The
	 * triangles are indices into the vertex array. A {@code null} vertex array
	 * means the cell has no mesh at all.
	 */
	record Cell( long id, double x, double y, double z, float[] verts, long[] tris )
	{}

	/**
	 * The vertices of a tetrahedron centered on (cx, cy, cz) with the given
	 * circumradius, interleaved x,y,z: the smallest possible closed 3D shape,
	 * with 4 vertices and 4 triangular faces. Useful for testing and as a
	 * stand-in for rough cell surfaces.
	 */
	private static float[] tetra( final double cx, final double cy, final double cz, final double r )
	{
		final double k = r / Math.sqrt( 3 );
		return new float[] {
				( float ) ( cx + k ), ( float ) ( cy + k ), ( float ) ( cz + k ),
				( float ) ( cx + k ), ( float ) ( cy - k ), ( float ) ( cz - k ),
				( float ) ( cx - k ), ( float ) ( cy + k ), ( float ) ( cz - k ),
				( float ) ( cx - k ), ( float ) ( cy - k ), ( float ) ( cz + k ) };
	}

	/**
	 * The 4 faces of the tetrahedron built by {@link #tetra}, as vertex
	 * indices.
	 */
	private static final long[] TETRA_TRIS = { 0, 1, 2, 0, 1, 3, 0, 2, 3, 1, 2, 3 };

	public static final void main( final String[] args ) throws IOException, GeffException
	{
		final Path path = Tutorial01MinimalGraph.tutorialDir.resolve( "meshes.zarr" );

		// Delete any previous run's output.
		FileUtils.deleteDirectory( path.toFile() );

		// ------------------------------------------------------------------------
		// Our data: 3 cells in 3D, two with a tetrahedral surface mesh, one
		// with none.
		// ------------------------------------------------------------------------
		final List< Cell > cells = List.of(
				new Cell( 0, 10.5, 20.5, 30.5, tetra( 10.5, 20.5, 30.5, 2.0 ), TETRA_TRIS ),
				new Cell( 1, 12.0, 21.0, 31.0, tetra( 12.0, 21.0, 31.0, 1.0 ), TETRA_TRIS ),
				new Cell( 2, 11.0, 20.8, 30.8, null, null ) );

		// ------------------------------------------------------------------------
		// Write the nodes.
		// ------------------------------------------------------------------------
		final GeffPropertyWriter< Cell > writer = new GeffPropertyWriter<>( cells, ElementType.NODE );
		writer.id( Cell::id )
				.add( "x", Cell::x )
				.add( "y", Cell::y )
				.add( "z", Cell::z );
		/*
		 * The mesh is registered with a single call: addMesh registers the
		 * mesh properties behind the scenes (mesh_vertices, mesh_triangles,
		 * and optionally the normals) with the dtypes and shapes mandated by
		 * the specification: vertices as var-length float32 (or float64 with
		 * the double flavor of addMesh), triangles as var-length int64. It
		 * also returns the MeshMetadata naming those properties, but we do
		 * not need it here: the metadata builder below picks it up from the
		 * writer.
		 *
		 * The accessors are nullable, as everywhere since step 4: a null array
		 * means the element has no mesh, and ALL the mesh properties must be
		 * null together for such elements. This is checked at write time.
		 */
		writer.addMesh( Cell::verts, Cell::tris );

		/*
		 * Meshes define 3D shapes: the graph must declare exactly 3 spatial
		 * axes (step 6), for the columns of the vertex array follow them. The
		 * mesh metadata was registered by addMesh, and the builder picks it
		 * up from the writer.
		 */
		final GeffMetadata metadata = writer.newMetadataBuilder()
				.axes(
						GeffAxis.createSpaceAxis( "x", GeffAxis.UNIT_MICROMETER ),
						GeffAxis.createSpaceAxis( "y", GeffAxis.UNIT_MICROMETER ),
						GeffAxis.createSpaceAxis( "z", GeffAxis.UNIT_MICROMETER ) )
				.build();

		// Write everything. The write validates the mesh first: a mesh
		// violating the specification (triangle indices out of bounds,
		// degenerate triangles, non-finite values, ...) fails before
		// anything is written.
		try (N5Writer n5 = IoUtils.createZarrWriter( path.toString() ))
		{
			writer.write( n5 );
			metadata.write( n5 );
		}

		// ------------------------------------------------------------------------
		// Read the graph back.
		// ------------------------------------------------------------------------
		try (N5Reader n5 = IoUtils.openZarrReader( path.toString() ))
		{
			final GeffMetadata readMetadata = GeffMetadata.readFromZarr( path.toString() );
			final MeshMetadata readMesh = readMetadata.getMesh();
			System.out.println( "Mesh specification:" );
			System.out.println( " - vertices property: " + readMesh.getVertices() );
			System.out.println( " - triangles property: " + readMesh.getTriangles() );
			System.out.println( " - vertex normals property: " + readMesh.getVertexNormals() );
			System.out.println( " - triangle normals property: " + readMesh.getTriangleNormals() );
			System.out.println( " - vertex axes: " + readMesh.getVertexAxes() );

			final GeffProperties nodeProps = PropertyReader.loadProperties( n5, ElementType.NODE );
			@SuppressWarnings( "unchecked" )
			final GeffProperty< FloatType > verts = ( GeffProperty< FloatType > ) nodeProps.properties().get( readMesh.getVertices() );
			@SuppressWarnings( "unchecked" )
			final GeffProperty< LongType > tris = ( GeffProperty< LongType > ) nodeProps.properties().get( readMesh.getTriangles() );

			System.out.println( "\nIterating over the cells:" );
			for ( int i = 0; i < nodeProps.numElements(); i++ )
			{
				nodeProps.elementIndex().set( i );
				if ( verts.isMissing() )
				{
					System.out.println( " - cell " + nodeProps.id().getAt().getInteger() + ": (no mesh)" );
					continue;
				}
				/*
				 * The per-element values are exposed as imglib2 arrays with
				 * dims (3, n): dimension 0 holds the 3 coordinates (or indices)
				 * and dimension 1 the vertices (or triangles). getAt( c, p )
				 * returns the c-th value of the p-th vertex (or triangle).
				 */
				final long nVerts = verts.values().dimension( 1 );
				final long nTris = tris.values().dimension( 1 );
				System.out.println( " - cell " + nodeProps.id().getAt().getInteger()
						+ ": mesh with " + nVerts + " vertices, " + nTris + " triangles" );
				// First vertex and first triangle, to show the layout:
				System.out.println( "     - vertex 0: (" + verts.getAt( 0, 0 ).get() + ", "
						+ verts.getAt( 1, 0 ).get() + ", " + verts.getAt( 2, 0 ).get() + ")" );
				System.out.println( "     - triangle 0: [" + tris.getAt( 0, 0 ).get() + ", "
						+ tris.getAt( 1, 0 ).get() + ", " + tris.getAt( 2, 0 ).get() + "]" );
			}
		}
	}
}
