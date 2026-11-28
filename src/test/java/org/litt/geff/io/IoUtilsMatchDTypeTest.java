package org.litt.geff.io;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.function.ToLongFunction;

import org.janelia.saalfeldlab.n5.N5Reader;
import org.janelia.saalfeldlab.n5.N5Writer;
import org.janelia.saalfeldlab.n5.imglib2.N5Utils;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.litt.geff.props.ElementType;
import org.litt.geff.props.FunctionTypes.ToDoubleArrayFunction;
import org.litt.geff.props.FunctionTypes.ToLongArrayFunction;
import org.litt.geff.props.GeffProperties;
import org.litt.geff.props.GeffProperty;

import net.imglib2.RandomAccessibleInterval;
import net.imglib2.type.numeric.integer.LongType;
import net.imglib2.type.numeric.real.DoubleType;

/**
 * Test that a property can be written with a DType different from its
 * imglib2 type (e.g. mesh triangles as {@code <i8}), and that impossible
 * conversions fail eagerly with a clear message.
 */
public class IoUtilsMatchDTypeTest
{

	record Node( int id, long[] tris, double[] vals )
	{}

	private static final ToLongFunction< Node > id = n -> n.id;

	/**
	 * A var-length property with an imglib2 UnsignedLongType value type can
	 * be written as {@code <i8} (what the mesh spec requires for triangle
	 * indices). The on-disk data dataset is int64 and reads back as imglib2
	 * LongType.
	 */
	@Test
	@DisplayName( "Write UnsignedLongType var-length property as <i8: data dataset is int64" )
	void testWriteAsInt64( @TempDir final Path dir ) throws IOException
	{
		final List< Node > nodes = List.of(
				new Node( 0, new long[] { 0, 1, 2, 2, 1, 3 }, new double[ 0 ] ),
				new Node( 1, new long[] { 0, 2, 4 }, new double[ 0 ] ) );

		final String path = dir.resolve( "int64.geff" ).toString();
		try (final N5Writer n5 = IoUtils.createZarrWriter( path ))
		{
			new GeffPropertyWriter<>( nodes, ElementType.NODE )
					.id( id, "<u8" )
					.add( "triangles", ( ToLongArrayFunction< Node > ) n -> n.tris, 2, n -> new long[] { n.tris.length / 3, 3 }, "<i8" )
					.write( n5, null, 0 );
		}

		try (final N5Reader n5 = IoUtils.openZarrReader( path ))
		{
			// The data dataset must be int64 (not uint64): reading it back
			// yields a LongType RAI. It is 1D: the flat concatenation of all
			// entries.
			final RandomAccessibleInterval< LongType > data = N5Utils.open( n5, "nodes/props/triangles/data" );
			assertEquals( 1, data.numDimensions() );
			assertEquals( 9, data.dimension( 0 ), "6 + 3 triangle indices" );
			// Node 0: two triangles [0,1,2] [2,1,3]; node 1: one triangle [0,2,4].
			for ( int i = 0; i < 6; i++ )
				assertEquals( new long[] { 0, 1, 2, 2, 1, 3 }[ i ], data.randomAccess().setPositionAndGet( i ).get() );
			for ( int i = 0; i < 3; i++ )
				assertEquals( new long[] { 0, 2, 4 }[ i ], data.randomAccess().setPositionAndGet( 6 + i ).get() );

			// The "values" dataset of the var-length property stays <u8.
			final RandomAccessibleInterval< ? > values = N5Utils.open( n5, "nodes/props/triangles/values" );
			assertInstanceOf( net.imglib2.type.numeric.integer.UnsignedLongType.class, values.randomAccess().get() );
		}
	}

	/**
	 * A floating-point imglib2 type cannot be written as an integer DType:
	 * this must fail eagerly with an IllegalArgumentException (either from
	 * the writer's DType check or from the write-time converter), not lazily
	 * with a ClassCastException.
	 */
	@Test
	@DisplayName( "Writing a DoubleType property as <i8 throws IllegalArgumentException" )
	void testFloatAsIntThrows( @TempDir final Path dir ) throws IOException
	{
		final List< Node > nodes = List.of( new Node( 0, new long[ 0 ], new double[] { 1, 2, 3 } ) );

		final String path = dir.resolve( "bad.geff" ).toString();
		assertThrows( IllegalArgumentException.class, () -> {
			try (final N5Writer n5 = IoUtils.createZarrWriter( path ))
			{
				new GeffPropertyWriter<>( nodes, ElementType.NODE )
						.id( id, "<u8" )
						.add( "vals", ( ToDoubleArrayFunction< Node > ) n -> n.vals, "<i8" )
						.write( n5, null, 0 );
			}
		} );
	}
}
