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
import java.util.Map;

import org.apache.commons.io.FileUtils;
import org.janelia.saalfeldlab.n5.N5Reader;
import org.janelia.saalfeldlab.n5.N5Writer;
import org.litt.geff.GeffAxis;
import org.litt.geff.GeffException;
import org.litt.geff.GeffMetadata;
import org.litt.geff.PropMetadata;
import org.litt.geff.io.GeffPropertyWriter;
import org.litt.geff.io.IoUtils;
import org.litt.geff.io.PropertyReader;
import org.litt.geff.props.ElementType;
import org.litt.geff.props.GeffProperties;
import org.litt.geff.props.GeffProperty;

import net.imglib2.type.numeric.real.DoubleType;

/**
 * Tutorial step 7: adding metadata to a property.
 * <p>
 * So far, the property manifest we wrote was the one the writer derived by
 * itself: each registered property appears in {@code node_props_metadata} with
 * its identifier, its dtype and its var-length flag, and nothing else. But the
 * manifest entry of a property, the {@code PropMetadata}, carries more: an
 * optional human-friendly <em>name</em>, a <em>description</em>, a
 * <em>unit</em>, and a bag of unknown attributes for fields introduced by
 * versions of the specification newer than this library. This step shows how to
 * fill them, and also the free-form {@code extra} object of the graph-level
 * metadata, the place for application-specific annotations.
 */
public class Tutorial07PropertyMetadata
{

	/**
	 * A cell in a time-lapse: its centroid in the image plane, in micrometers,
	 * and two measured features. The area is in square micrometers; the speed
	 * is a mean velocity over the last frame interval, in micrometers per
	 * minute.
	 */
	record Cell( long id, double x, double y, double area, double speed )
	{}

	public static final void main( final String[] args ) throws IOException, GeffException
	{
		final Path path = Tutorial01MinimalGraph.tutorialDir.resolve( "prop-metadata.zarr" );

		// Delete any previous run's output.
		FileUtils.deleteDirectory( path.toFile() );

		// ------------------------------------------------------------------------
		// Our data: 3 cells.
		// ------------------------------------------------------------------------
		final List< Cell > cells = List.of(
				new Cell( 0, 10.5, 20.5, 42.7, 1.2 ),
				new Cell( 1, 12.0, 21.0, 38.1, 0.9 ),
				new Cell( 2, 11.0, 20.8, 45.0, 1.5 ) );

		// ------------------------------------------------------------------------
		// Write the nodes.
		// ------------------------------------------------------------------------
		final GeffPropertyWriter< Cell > writer = new GeffPropertyWriter<>( cells, ElementType.NODE );
		writer.id( Cell::id )
				.add( "x", Cell::x )
				.add( "y", Cell::y )
				.add( "area", Cell::area )
				.add( "speed", Cell::speed );

		/*
		 * The writer already knows everything technical about the manifest: the
		 * identifier, the dtype (derived from the accessor type, or the one
		 * given as an extra argument to add()) and the var-length flag. So we
		 * build the metadata from the writer, and complete the human part
		 * afterwards: the PropMetadata entries are mutable, and their setters
		 * are the way to add the unit, the name and the description.
		 *
		 * The builder call also sets the free-form `extra` object of the
		 * geff metadata: a bag of application-specific keys and values that
		 * the core specification does not reserve. Anything you put there
		 * survives the round trip untouched; consumers that do not know
		 * about it ignore it.
		 */
		final GeffMetadata metadata = writer.newMetadataBuilder()
				.extra( Map.of(
						"experiment", "test plate 42",
						"microscope", "Nikon Ti2, 60x NA 1.4",
						"acquisition_date", "2026-12-04" ) )
				.build();
		final Map< String, PropMetadata > manifest = metadata.getNodePropsMetadata();
		manifest.get( "x" ).setUnit( GeffAxis.UNIT_MICROMETER );
		manifest.get( "y" ).setUnit( GeffAxis.UNIT_MICROMETER );
		manifest.get( "area" ).setUnit( "square micrometer" );
		manifest.get( "area" ).setName( "Cell area" );
		manifest.get( "area" ).setDescription( "Projected area of the cell segmentation, measured on the raw image." );
		manifest.get( "speed" ).setUnit( "micrometer per minute" );
		manifest.get( "speed" ).setName( "Mean speed" );
		manifest.get( "speed" ).setDescription( "Mean velocity over the last frame interval, computed with a 3-frame window." );

		/*
		 * The unknown attributes are the forward-compatibility hatch: fields
		 * that a newer version of the specification may add to a manifest
		 * entry. geff-java preserves them (on read, they land in
		 * getUnknownAttributes()), and on write you may add your own: they are
		 * stored next to the known fields of the entry.
		 */
		manifest.get( "area" ).getUnknownAttributes().put( "segmentation_method", "cellpose" );

		// Write everything.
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
			final Map< String, PropMetadata > readManifest = readMetadata.getNodePropsMetadata();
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

			// The free-form extra object survives the round trip untouched.
			System.out.println( "Extra metadata: " + readMetadata.getExtra() );

			// The values themselves are read as in step 1; nothing changed
			// for them. Let's just verify the area of the first cell.
			final GeffProperties nodeProps = PropertyReader.loadProperties( n5, ElementType.NODE );
			nodeProps.elementIndex().set( 0 );
			@SuppressWarnings( "unchecked" )
			final GeffProperty< DoubleType > area = ( GeffProperty< DoubleType > ) nodeProps.properties().get( "area" );
			System.out.println( "\nArea of the first cell: " + area.getAt().get() + " "
					+ readManifest.get( "area" ).getUnit() );
		}
	}
}
