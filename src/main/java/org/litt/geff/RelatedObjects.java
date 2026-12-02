package org.litt.geff;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * The collection of {@link RelatedObject} of a geff file, corresponding to the
 * {@code geff/related_objects} metadata. Since it extends {@link ArrayList},
 * it is serialized by Gson as a JSON array of {@link RelatedObject} objects,
 * as required by the GEFF specification.
 * <p>
 * Example:
 *
 * <pre>
 * final RelatedObjects relatedObjects = new RelatedObjects()
 *         .image( "../raw/" )
 *         .labels( "../segmentation/", "seg_id" );
 * metadata.setRelatedObjects( relatedObjects );
 * </pre>
 *
 * @see <a href=
 *      "https://liveimagetrackingtools.org/geff/latest/specification/">GEFF
 *      specification</a>
 * @author Jean-Yves Tinevez
 */
public final class RelatedObjects extends ArrayList< RelatedObject >
{

	private static final long serialVersionUID = 1L;

	/**
	 * Add a related object of type 'labels' with the specified path and node
	 * property.
	 *
	 * @param path
	 *            Path of the labels, relative to the geff directory (see
	 *            {@link RelatedObject} for the exact convention). It is
	 *            strongly recommended all related objects are stored as
	 *            siblings of the geff group within the top-level zarr group.
	 * @param nodeProp
	 *            Node property that links the labels to the nodes of the
	 *            graph: the property storing the label of each node in the
	 *            label image, typically the special {@code seg_id} property
	 *            of the specification.
	 * @return this RelatedObjects instance for method chaining.
	 */
	public RelatedObjects labels( final String path, final String nodeProp )
	{
		add( new RelatedObject( RelatedObject.TYPE_LABELS, path, nodeProp ) );
		return this;
	}

	/**
	 * Add a related object of type 'image' with the specified path.
	 *
	 * @param path
	 *            Path of the image, relative to the geff directory (see
	 *            {@link RelatedObject} for the exact convention). It is
	 *            strongly recommended all related objects are stored as
	 *            siblings of the geff group within the top-level zarr group.
	 * @return this RelatedObjects instance for method chaining.
	 */
	public RelatedObjects image( final String path )
	{
		add( new RelatedObject( RelatedObject.TYPE_IMAGE, path ) );
		return this;
	}

	/**
	 * Add a related object of type 'geff' with the specified path, for
	 * GEFFception (a geff file nested within another one).
	 *
	 * @param path
	 *            Path of the nested geff file, relative to the geff directory
	 *            (see {@link RelatedObject} for the exact convention).
	 * @return this RelatedObjects instance for method chaining.
	 */
	public RelatedObjects geff( final String path )
	{
		add( new RelatedObject( RelatedObject.TYPE_GEFF, path ) );
		return this;
	}

	/**
	 * Add a related object of type 'geff' with the specified path and node
	 * property, for GEFFception (a geff file nested within another one),
	 * mapping the nodes of this graph to the nodes of the nested one.
	 * <p>
	 * The node property of this graph is the one whose values are the node
	 * ids of the nested geff file: node {@code i} of this graph maps to the
	 * node with id {@code nodeProp(i)} of the nested graph. The property is
	 * typically a track or lineage id, for properties that apply to an
	 * entire tracklet or lineage rather than to an individual node.
	 *
	 * @param path
	 *            Path of the nested geff file, relative to the geff directory
	 *            (see {@link RelatedObject} for the exact convention).
	 * @param nodeProp
	 *            Node property of this graph that maps its nodes to the node
	 *            ids of the nested geff file.
	 * @return this RelatedObjects instance for method chaining.
	 */
	public RelatedObjects geff( final String path, final String nodeProp )
	{
		add( new RelatedObject( RelatedObject.TYPE_GEFF, path, nodeProp ) );
		return this;
	}

	/**
	 * Returns all the related objects of this collection.
	 *
	 * @return an unmodifiable view of the related objects.
	 */
	public List< RelatedObject > getObjects()
	{
		return List.copyOf( this );
	}

	/**
	 * Returns all the related objects of type 'image'.
	 *
	 * @return the image related objects.
	 */
	public List< RelatedObject > getImages()
	{
		return stream().filter( obj -> RelatedObject.TYPE_IMAGE.equals( obj.getType() ) ).collect( Collectors.toList() );
	}

	/**
	 * Returns all the related objects of type 'labels'.
	 *
	 * @return the labels related objects.
	 */
	public List< RelatedObject > getLabels()
	{
		return stream().filter( obj -> RelatedObject.TYPE_LABELS.equals( obj.getType() ) ).collect( Collectors.toList() );
	}

	/**
	 * Returns all the related objects of type 'geff', for GEFFception.
	 *
	 * @return the geff related objects.
	 */
	public List< RelatedObject > getGeffObjects()
	{
		return stream().filter( obj -> RelatedObject.TYPE_GEFF.equals( obj.getType() ) ).collect( Collectors.toList() );
	}

	/**
	 * Returns the paths of all the related objects of type 'image'.
	 *
	 * @return the paths of the image related objects.
	 */
	public List< String > getImagePaths()
	{
		return getImages().stream().map( RelatedObject::getPath ).collect( Collectors.toList() );
	}
}
