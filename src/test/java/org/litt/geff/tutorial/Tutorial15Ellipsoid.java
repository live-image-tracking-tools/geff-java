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
import org.litt.geff.io.GeffPropertyWriter;
import org.litt.geff.io.IoUtils;
import org.litt.geff.io.PropertyReader;
import org.litt.geff.props.ElementType;
import org.litt.geff.props.GeffProperties;
import org.litt.geff.props.GeffProperty;
import org.litt.geff.validate.GeffValidationError;
import org.litt.geff.validate.GeffValidationReport;
import org.litt.geff.validate.GeffValidator;

import net.imglib2.type.numeric.real.DoubleType;

/**
 * Tutorial step 15: the ellipsoid shape.
 * <p>
 * Step 3 gave nodes a spherical shape. A sphere is defined by a single positive
 * number, its radius. An ellipsoid is the next step in expressiveness: it is
 * defined by a (d, d) covariance matrix, where d is the number of spatial
 * dimensions. The matrix must be symmetric and positive-definite, which the
 * {@code GeffValidator} checks, and it is stored as a fixed-length matrix
 * property on nodes. The metadata tags the property through the
 * {@code geff/ellipsoid} attribute.
 * <p>
 * We write four cells, two of which have ellipsoid shapes, then read them back
 * and validate the file. Finally we deliberately corrupt the covariances of a
 * second file and see the validator report the violations.
 */
public class Tutorial15Ellipsoid
{

	record Cell( long id, double x, double y, double z, double[] covariance )
	{}

	public static final void main( final String[] args ) throws IOException, GeffException
	{
		final Path path = Tutorial01MinimalGraph.tutorialDir.resolve( "ellipsoids.zarr" );

		// Delete any previous run's output.
		FileUtils.deleteDirectory( path.toFile() );

		// ------------------------------------------------------------------------
		// Four cells, three of them with a covariance matrix.
		// ------------------------------------------------------------------------
		/*
		 * The covariance matrix of an ellipsoid is a symmetric
		 * positive-definite (d, d) matrix, d being the number of spatial
		 * dimensions (3 here). Its eigenvalues are the squared semi-axes
		 * lengths, and its eigenvectors the ellipsoid axes orientations.
		 *
		 * The writer API takes the matrix as a FLAT array in C order (numpy:
		 * last dimension fastest): the 9 values of a 3x3 matrix, row-major, so
		 * index (r, c) sits at position 3*r + c.
		 */

		// diag(1, 2^2, 0.5^2):
		final double[] diag = { 1., 0., 0., 0., 4., 0., 0., 0., 0.25 };
		// Rz(45) diag(4,1,1) Rz(45)^T:
		final double[] rotated = { 2.5, -1.5, 0., -1.5, 2.5, 0., 0., 0., 1. };
		// 0.5^2 identity:
		final double[] round = { 0.25, 0., 0., 0., 0.25, 0., 0., 0., 0.25 };

		final List< Cell > cells = List.of(
				new Cell( 0, 10., 20., 30., diag ),
				new Cell( 1, 40., 20., 30., rotated ),
				new Cell( 2, 70., 20., 30., round ),
				// A cell whose shape was not measured: its covariance is
				// missing, recorded in the property's missing mask (step 4).
				new Cell( 3, 100., 20., 30., null ) );

		// ------------------------------------------------------------------------
		// Write the nodes.
		// ------------------------------------------------------------------------
		final GeffPropertyWriter< Cell > nodeWriter = new GeffPropertyWriter<>( cells, ElementType.NODE );
		nodeWriter.id( Cell::id )
				.add( "x", Cell::x )
				.add( "y", Cell::y )
				.add( "z", Cell::z )
				/*
				 * The covariance is a FIXED-LENGTH matrix property: the add()
				 * overload takes the per-element dimensions in numpy order
				 * (slowest axis first), {3, 3} here. Every element's entry must
				 * be a flat array of exactly 9 values.
				 */
				.add( "covariance3d", Cell::covariance, new long[] { 3, 3 } );

		/*
		 * Metadata. The ellipsoid shape is specified by tagging the property in
		 * the metadata, exactly like the sphere of step 3. The ellipsoid check
		 * needs the spatial axes: the validator derives d, the matrix
		 * dimension, from the number of spatial axes. So we declare x, y, z as
		 * space axes with a unit, as in step 6.
		 */
		final GeffAxis x = GeffAxis.createSpaceAxis( "x", GeffAxis.UNIT_MICROMETER );
		final GeffAxis y = GeffAxis.createSpaceAxis( "y", GeffAxis.UNIT_MICROMETER );
		final GeffAxis z = GeffAxis.createSpaceAxis( "z", GeffAxis.UNIT_MICROMETER );

		final GeffMetadata metadata = GeffMetadata.builder()
				.fillFrom( nodeWriter )
				.axes( x, y, z )
				.ellipsoid( "covariance3d" )
				.build();

		try (N5Writer n5 = IoUtils.createZarrWriter( path.toString() ))
		{
			nodeWriter.write( n5 );
			metadata.write( n5 );
		}

		// ------------------------------------------------------------------------
		// Read the graph back.
		// ------------------------------------------------------------------------
		try (N5Reader n5 = IoUtils.openZarrReader( path.toString() ))
		{
			final GeffMetadata readMetadata = GeffMetadata.readFromZarr( path.toString() );
			System.out.println( "Property for the ellipsoid shape: " + readMetadata.getEllipsoid() );
			// prints:
			// Property for the ellipsoid shape: covariance3d

			final GeffProperties nodeProps = PropertyReader.loadProperties( n5, ElementType.NODE );
			@SuppressWarnings( "unchecked" )
			final GeffProperty< DoubleType > covariance = ( GeffProperty< DoubleType > ) ( GeffProperty< ? > ) nodeProps.property( "covariance3d" );

			System.out.println( "covariance.numElements() = " + covariance.numElements() );
			System.out.println( "covariance.numDimensions() = " + covariance.numDimensions() );
			System.out.println( "covariance.isOptional() = " + covariance.isOptional() );
			// prints:
			// covariance.numElements() = 4
			// covariance.numDimensions() = 2
			// covariance.isOptional() = true

			/*
			 * The per-element value is a (3, 3) matrix. getAt( p, q ) takes
			 * imglib2 indices, where dimension 0 is the FASTEST one, and the
			 * imglib2 dimensions are the numpy ones reversed: dimension 0 is
			 * the matrix COLUMN, dimension 1 the matrix ROW. So getAt( c, r )
			 * returns the entry at row r, column c. Let's print each matrix in
			 * the natural, row-major math order:
			 */
			System.out.println();
			for ( int i = 0; i < covariance.numElements(); ++i )
			{
				covariance.elementIndex().set( i );
				if ( covariance.isMissing() )
				{
					System.out.println( i + ": missing covariance" );
					continue;
				}
				System.out.println( i + ": covariance =" );
				for ( int r = 0; r < 3; ++r )
				{
					System.out.println( "        [ " + covariance.getAt( 0, r ).get() + ", "
							+ covariance.getAt( 1, r ).get() + ", "
							+ covariance.getAt( 2, r ).get() + " ]" );
				}
			}
			// prints:
			// 0: covariance =
			// [ 1.0, 0.0, 0.0 ]
			// [ 0.0, 4.0, 0.0 ]
			// [ 0.0, 0.0, 0.25 ]
			// 1: covariance =
			// [ 2.5, -1.5, 0.0 ]
			// [ -1.5, 2.5, 0.0 ]
			// [ 0.0, 0.0, 1.0 ]
			// 2: covariance =
			// [ 0.25, 0.0, 0.0 ]
			// [ 0.0, 0.25, 0.0 ]
			// [ 0.0, 0.0, 0.25 ]
			// 3: missing covariance

			// ------------------------------------------------------------------------
			// Validation.
			// ------------------------------------------------------------------------
			/*
			 * This is the first tutorial to use GeffValidator: the tool that
			 * checks a GEFF file, or a graph held in memory, against the
			 * specification. Earlier tutorials met its cousins: the metadata
			 * builder validates itself at build() time (step 6), and the
			 * writer pre-flights the mesh data it is about to write (step 8).
			 * What is new here is the full check, over the property DATA as
			 * well: per element, the covariance must be a (d, d) matrix with
			 * d the number of spatial axes, finite, symmetric and
			 * positive-definite. Missing elements are skipped.
			 *
			 * The validator has two entry points. validate( N5Reader ) opens
			 * the metadata and the properties of a file itself: use it to
			 * check a file on disk. validate( GeffMetadata, GeffProperties )
			 * checks an in-memory graph, and takes the edges properties as an
			 * optional third argument: use it before writing. We will do
			 * exactly that on the corrupt graph below.
			 *
			 * Both return a GeffValidationReport and NEVER throw. The report
			 * collects ALL the violations found in one pass: isValid() says
			 * whether there were none; errors() lists them, each a
			 * GeffValidationError with the name of the check, a message, and
			 * the element index it concerns (-1 for metadata-level problems);
			 * and throwIfInvalid() throws an UNCHECKED
			 * GeffValidationException carrying the report, for callers that
			 * just want to fail.
			 */
			final GeffValidationReport report = GeffValidator.validate( n5 );
			System.out.println( "\nValid file: isValid() = " + report.isValid() );
			// prints:
			// Valid file: isValid() = true
		}

		// ------------------------------------------------------------------------
		// A corrupt file, caught by the validator.
		// ------------------------------------------------------------------------
		/*
		 * Note that the WRITE side does not check ellipsoid data (only meshes
		 * are validated by the writer, before writing). So we can write a file
		 * with bad covariances and let the validator catch them. Element 0 gets
		 * a non-symmetric matrix, element 2 a matrix that is not
		 * positive-definite (a negative eigenvalue):
		 */
		final Path corruptPath = Tutorial01MinimalGraph.tutorialDir.resolve( "ellipsoids-corrupt.zarr" );
		FileUtils.deleteDirectory( corruptPath.toFile() );

		final List< Cell > corruptCells = List.of(
				// not symmetric:
				new Cell( 0, 10., 20., 30., new double[] { 1., 1., 0., 0., 1., 0., 0., 0., 1. } ),
				new Cell( 1, 40., 20., 30., rotated ),
				// not positive-definite:
				new Cell( 2, 70., 20., 30., new double[] { 1., 0., 0., 0., -1., 0., 0., 0., 1. } ),
				new Cell( 3, 100., 20., 30., null ) );

		final GeffPropertyWriter< Cell > corruptWriter = new GeffPropertyWriter<>( corruptCells, ElementType.NODE );
		corruptWriter.id( Cell::id )
				.add( "x", Cell::x )
				.add( "y", Cell::y )
				.add( "z", Cell::z )
				.add( "covariance3d", Cell::covariance, new long[] { 3, 3 } );
		final GeffMetadata corruptMetadata = GeffMetadata.builder()
				.fillFrom( corruptWriter )
				.axes( x, y, z )
				.ellipsoid( "covariance3d" )
				.build();

		/*
		 * The in-memory entry point, on the corrupt graph BEFORE it is even
		 * written: createGeffProperties() harvests the properties the same
		 * way write() does, and the validator reports the same violations.
		 * Checking before writing is the point of this entry point: an
		 * application can refuse to persist a graph it knows is wrong.
		 */
		final GeffValidationReport memoryReport = GeffValidator.validate( corruptMetadata, corruptWriter.createGeffProperties() );
		System.out.println( "\nCorrupt graph in memory: isValid() = " + memoryReport.isValid() );
		for ( final GeffValidationError error : memoryReport.errors() )
			System.out.println( "  error: " + error );
		// prints:
		// Corrupt graph in memory: isValid() = false
		//   error: [ellipsoid] Ellipsoid covariance matrices must be
		//   symmetric. (element 0)
		//   error: [ellipsoid] Ellipsoid covariance matrices must be
		//   positive-definite. (element 0)
		//   error: [ellipsoid] Ellipsoid covariance matrices must be
		//   positive-definite. (element 2)

		try (N5Writer n5 = IoUtils.createZarrWriter( corruptPath.toString() ))
		{
			corruptWriter.write( n5 );
			corruptMetadata.write( n5 );
		}

		try (N5Reader n5 = IoUtils.openZarrReader( corruptPath.toString() ))
		{
			final GeffValidationReport report = GeffValidator.validate( n5 );
			System.out.println( "\nCorrupt file: isValid() = " + report.isValid() );
			for ( final GeffValidationError error : report.errors() )
				System.out.println( "  error: " + error );
			// prints:
			// Corrupt file: isValid() = false
			//   error: [ellipsoid] Ellipsoid covariance matrices must be
			//   symmetric. (element 0)
			//   error: [ellipsoid] Ellipsoid covariance matrices must be
			//   positive-definite. (element 0)
			//   error: [ellipsoid] Ellipsoid covariance matrices must be
			//   positive-definite. (element 2)
			//
			// Element 0 fails TWO checks: its matrix is not symmetric, and as
			// a consequence it is not positive-definite either (the Cholesky
			// decomposition fails on a non-symmetric matrix). Element 2 has a
			// negative eigenvalue and fails only the positive-definite check.
			// The report aggregates everything: no fail-fast, all the
			// violations are listed, so fixing the data is a single pass.
		}
	}
}
