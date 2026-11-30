package org.litt.geff.io;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.ToDoubleFunction;
import java.util.function.ToIntFunction;
import java.util.function.ToLongFunction;

import org.janelia.saalfeldlab.n5.Compression;
import org.janelia.saalfeldlab.n5.DataType;
import org.janelia.saalfeldlab.n5.N5Writer;
import org.janelia.saalfeldlab.n5.RawCompression;
import org.janelia.saalfeldlab.n5.imglib2.N5Utils;
import org.janelia.saalfeldlab.n5.zarr.DType;
import org.litt.geff.GeffMetadata;
import org.litt.geff.MeshMetadata;
import org.litt.geff.PropMetadata;
import org.litt.geff.io.IoUtils.DatasetPaths;
import org.litt.geff.props.ElementIndex;
import org.litt.geff.props.ElementType;
import org.litt.geff.props.FixedLengthProperty;
import org.litt.geff.props.FunctionTypes.ToBooleanArrayFunction;
import org.litt.geff.props.FunctionTypes.ToBooleanFunction;
import org.litt.geff.props.FunctionTypes.ToByteArrayFunction;
import org.litt.geff.props.FunctionTypes.ToByteFunction;
import org.litt.geff.props.FunctionTypes.ToDoubleArrayFunction;
import org.litt.geff.props.FunctionTypes.ToFloatArrayFunction;
import org.litt.geff.props.FunctionTypes.ToFloatFunction;
import org.litt.geff.props.FunctionTypes.ToIntArrayFunction;
import org.litt.geff.props.FunctionTypes.ToLongArrayFunction;
import org.litt.geff.props.FunctionTypes.ToMaybeBooleanArrayFunction;
import org.litt.geff.props.FunctionTypes.ToMaybeBooleanFunction;
import org.litt.geff.props.FunctionTypes.ToMaybeByteArrayFunction;
import org.litt.geff.props.FunctionTypes.ToMaybeByteFunction;
import org.litt.geff.props.FunctionTypes.ToMaybeDoubleArrayFunction;
import org.litt.geff.props.FunctionTypes.ToMaybeDoubleFunction;
import org.litt.geff.props.FunctionTypes.ToMaybeFloatArrayFunction;
import org.litt.geff.props.FunctionTypes.ToMaybeFloatFunction;
import org.litt.geff.props.FunctionTypes.ToMaybeIntArrayFunction;
import org.litt.geff.props.FunctionTypes.ToMaybeIntFunction;
import org.litt.geff.props.FunctionTypes.ToMaybeLongArrayFunction;
import org.litt.geff.props.FunctionTypes.ToMaybeLongFunction;
import org.litt.geff.props.FunctionTypes.ToMaybeShortArrayFunction;
import org.litt.geff.props.FunctionTypes.ToMaybeShortFunction;
import org.litt.geff.props.FunctionTypes.ToMaybeStringFunction;
import org.litt.geff.props.FunctionTypes.ToShortArrayFunction;
import org.litt.geff.props.FunctionTypes.ToShortFunction;
import org.litt.geff.props.FunctionTypes.ToStringFunction;
import org.litt.geff.props.GeffProperties;
import org.litt.geff.props.GeffProperty;
import org.litt.geff.props.GeffPropertyType;
import org.litt.geff.props.ImgBacked;
import org.litt.geff.props.Maybe.MaybeDoubleArray;
import org.litt.geff.props.Maybe.MaybeFloatArray;
import org.litt.geff.props.Maybe.MaybeLongArray;
import org.litt.geff.props.PropertyAdapter;
import org.litt.geff.props.PropertyAdapters;
import org.litt.geff.props.StringAsVarLengthPropertyAdapter;
import org.litt.geff.props.VarLengthData;
import org.litt.geff.props.VarLengthDataImpl;
import org.litt.geff.props.VarLengthWriteProperty;
import org.litt.geff.validate.GeffValidator;

import net.imglib2.FinalInterval;
import net.imglib2.RandomAccessibleInterval;
import net.imglib2.img.array.ArrayImgFactory;
import net.imglib2.type.NativeType;
import net.imglib2.type.Type;
import net.imglib2.type.logic.BitType;
import net.imglib2.type.numeric.IntegerType;
import net.imglib2.type.numeric.integer.ByteType;
import net.imglib2.type.numeric.integer.IntType;
import net.imglib2.type.numeric.integer.LongType;
import net.imglib2.type.numeric.integer.ShortType;
import net.imglib2.type.numeric.integer.UnsignedByteType;
import net.imglib2.type.numeric.integer.UnsignedIntType;
import net.imglib2.type.numeric.integer.UnsignedLongType;
import net.imglib2.type.numeric.integer.UnsignedShortType;
import net.imglib2.type.numeric.real.DoubleType;
import net.imglib2.type.numeric.real.FloatType;
import net.imglib2.util.Cast;
import net.imglib2.view.Views;


/**
 * Builder for harvesting properties from a collection of client objects and
 * writing them to a geff hierarchy.
 * <p>
 * The client's node or edge class is described by registering one accessor
 * method per geff property: {@code id(...)} for the (mandatory) element ids,
 * and {@code add(identifier, ...)} for everything else. The terminal operations
 * {@link #write(N5Writer)} and {@link #createGeffProperties()} then make a
 * single pass over the collection and harvest property values into intermediate
 * storage. {@link #write(N5Writer)} then writes these to Zarr, {@link
 * #createGeffProperties()} returns them as {@link GeffProperties}.
 * <pre>{@code
 * record Node(long id, double x, double y, int t) {
 *     double[] doublePos() { return new double[] { x, y }; }
 *     float[] floatPos()   { return new float[] { (float) x, (float) y }; }
 * }
 *
 * List<Node> nodes = ...;
 * try (N5Writer n5 = new N5ZarrWriter(path)) {
 *     new GeffPropertyWriter<>(nodes, NODE)
 *             .id(Node::id, "<u8")
 *             .add("x", Node::x)                            // scalar
 *             .add("y", node -> new MaybeDouble(node.y()))  // scalar, optional
 *             .add("doublePos", Node::doublePos, 2)         // fixed-length (2)
 *             .add("floatPos", Node::floatPos)              // var-length
 *             .add("name", Node::toString)                  // converted to var-length uint8
 *             .write(n5);
 * }
 * }</pre>
 *
 * <h2>Choosing the overload</h2>
 *
 * The kind of property that is written is determined by the accessor's
 * signature, not by an explicit descriptor:
 * <ul>
 * <li>a scalar accessor ({@code Node::x}, that is, {@link ToDoubleFunction} and
 *     the corresponding scalar interfaces in
 *     {@link org.litt.geff.props.FunctionTypes}) yields a
 *     scalar property;</li>
 * <li>an array accessor with an explicit {@code length} argument yields a
 *     fixed-length vector property of that length;</li>
 * <li>an array accessor <em>without</em> {@code length} yields a var-length
 *     property, whose rows may differ in length per element;</li>
 * <li>an array accessor with a {@code numDimensions} argument and a dims
 *     function yields an n-dimensional var-length property: each element's
 *     entry is an array of that rank, given flattened (numpy C order, last
 *     dimension fastest) and with its shape in numpy order (slowest dimension
 *     first) by the dims function. E.g. a polygon is {@code numDimensions=2},
 *     flat X,Y-interleaved points, and a dims function returning {@code
 *     {n_points, 2}}. On the in-memory {@code RandomAccessibleInterval}, the
 *     dimensions are the imglib2 ones (fastest dimension first, e.g. {@code
 *     {2, n_points}}), as everywhere when a Zarr array enters the imglib2
 *     world;</li>
 * <li>an accessor returning one of the {@link org.litt.geff.props.Maybe} types
 *     yields an optional property, which additionally writes a {@code missing}
 *     dataset;</li>
 * <li>an accessor returning {@code String} is encoded as UTF-8 and stored as a
 *     var-length {@code uint8} property.</li>
 * </ul>
 * The Java return type also picks the imglib2 type of the column, and with it
 * the default Zarr dtype ({@code double} to {@code <f8}, {@code long} to
 * {@code <u8}, and so on). The optional trailing {@code typestr} argument
 * overrides that dtype. It must agree with the column's data type up to
 * signedness &mdash; {@code "<i8"} for a {@code long} accessor is accepted,
 * {@code "<i4"} is not &mdash; and is rejected with an
 * {@link IllegalArgumentException} otherwise.
 *
 * <h2>Notes</h2>
 *
 * <ul>
 * <li>An id property is mandatory. Both terminal operations throw
 *     {@link IllegalStateException} if {@code id(...)} was never called.</li>
 * <li>Values are harvested into in-memory {@code ArrayImg}s before they are
 *     written, so the property data of all elements has to fit into RAM.</li>
 * <li>Only property datasets are written (see {@link DatasetPaths}:
 *     {@code <elementType>/props/<identifier>/values}, plus {@code missing} and
 *     {@code data} where applicable). Geff metadata (version, axes,
 *     {@code props_metadata}) is not written by this class.</li>
 * </ul>
 *
 * @param <O> type of the client's node or edge objects
 */
public class GeffPropertyWriter<O> {

    private final ElementType elementType;
    private final Collection<O> objects; //
    private final int numElements;
    private final ElementIndex elementIndex;

    private final List<Consumer<O>> setters = new ArrayList<>();

    private GeffProperty<? extends IntegerType<?>> id = null;
    private DType idDType = null;

    private final List<GeffProperty<?>> props = new ArrayList<>();
    private final List<DType> propsDTypes = new ArrayList<>();

    /**
     * The mesh specification built by {@link #addMesh(...)}, if it was called.
     * Kept so that {@link #write(N5Writer, Compression, int, String)} can
     * validate the harvested mesh data before writing it.
     */
    private MeshMetadata meshMetadata = null;


    /**
     * Create a new {@code GeffPropertyWriter}.
     *
     * @param objects     the objects from which to extract properties
     *                    (collection of the client's Node or Edge objects)
     * @param elementType which type of element ({@code NODE} or {@code
     *                    EDGE}) the property refers to
     */
    public GeffPropertyWriter(
            final Collection<O> objects,
            final ElementType elementType) {

        this.elementType = elementType;
        this.objects = objects;
        numElements = objects.size();
        elementIndex = new ElementIndex();
    }

    public GeffPropertyWriter<O> id(final ToByteFunction<O> supplier)  {return id(PropertyAdapters.wrap("id", supplier), null);}
    public GeffPropertyWriter<O> id(final ToShortFunction<O> supplier) {return id(PropertyAdapters.wrap("id", supplier), null);}
    public GeffPropertyWriter<O> id(final ToIntFunction<O> supplier)   {return id(PropertyAdapters.wrap("id", supplier), null);}
    public GeffPropertyWriter<O> id(final ToLongFunction<O> supplier)  {return id(PropertyAdapters.wrap("id", supplier), null);}

    public GeffPropertyWriter<O> id(final ToByteFunction<O> supplier, final String typestr)  {return id(PropertyAdapters.wrap("id", supplier), typestr);}
    public GeffPropertyWriter<O> id(final ToShortFunction<O> supplier, final String typestr) {return id(PropertyAdapters.wrap("id", supplier), typestr);}
    public GeffPropertyWriter<O> id(final ToIntFunction<O> supplier, final String typestr)   {return id(PropertyAdapters.wrap("id", supplier), typestr);}
    public GeffPropertyWriter<O> id(final ToLongFunction<O> supplier, final String typestr)  {return id(PropertyAdapters.wrap("id", supplier), typestr);}

    public GeffPropertyWriter<O> id(final ToByteArrayFunction<O> supplier, final int length)  {return id(supplier, length, null);}
    public GeffPropertyWriter<O> id(final ToShortArrayFunction<O> supplier, final int length) {return id(supplier, length, null);}
    public GeffPropertyWriter<O> id(final ToIntArrayFunction<O> supplier, final int length)   {return id(supplier, length, null);}
    public GeffPropertyWriter<O> id(final ToLongArrayFunction<O> supplier, final int length)  {return id(supplier, length, null);}

    public GeffPropertyWriter<O> id(final ToByteArrayFunction<O> supplier, final int length, final String typestr)  {return id(PropertyAdapters.wrap("id", supplier, length), typestr);}
    public GeffPropertyWriter<O> id(final ToShortArrayFunction<O> supplier, final int length, final String typestr) {return id(PropertyAdapters.wrap("id", supplier, length), typestr);}
    public GeffPropertyWriter<O> id(final ToIntArrayFunction<O> supplier, final int length, final String typestr)   {return id(PropertyAdapters.wrap("id", supplier, length), typestr);}
    public GeffPropertyWriter<O> id(final ToLongArrayFunction<O> supplier, final int length, final String typestr)  {return id(PropertyAdapters.wrap("id", supplier, length), typestr);}

    /**
     * Registers the id of graph edges as the pair of node ids
     * {@code [source, target]}, built from two accessors. This is the natural
     * form for edge models that expose the source and the target directly:
     * the length is implicitly 2, and the column order — the one of the GEFF
     * specification, which matters for directed graphs — is stated by the
     * order of the accessors rather than by the layout of an array.
     * <p>
     * As with the other id overloads, bare lambdas are ambiguous here; use
     * method references or explicitly typed accessors.
     *
     * @param source
     *            accessor returning the source node id
     * @param target
     *            accessor returning the target node id
     */
    public GeffPropertyWriter<O> id(final ToByteFunction<O> source, final ToByteFunction<O> target)  {return id(PropertyAdapters.wrap("id", source, target), null);}
    public GeffPropertyWriter<O> id(final ToShortFunction<O> source, final ToShortFunction<O> target) {return id(PropertyAdapters.wrap("id", source, target), null);}
    public GeffPropertyWriter<O> id(final ToIntFunction<O> source, final ToIntFunction<O> target)   {return id(PropertyAdapters.wrap("id", source, target), null);}
    public GeffPropertyWriter<O> id(final ToLongFunction<O> source, final ToLongFunction<O> target)  {return id(PropertyAdapters.wrap("id", source, target), null);}

    public GeffPropertyWriter<O> id(final ToByteFunction<O> source, final ToByteFunction<O> target, final String typestr)  {return id(PropertyAdapters.wrap("id", source, target), typestr);}
    public GeffPropertyWriter<O> id(final ToShortFunction<O> source, final ToShortFunction<O> target, final String typestr) {return id(PropertyAdapters.wrap("id", source, target), typestr);}
    public GeffPropertyWriter<O> id(final ToIntFunction<O> source, final ToIntFunction<O> target, final String typestr)   {return id(PropertyAdapters.wrap("id", source, target), typestr);}
    public GeffPropertyWriter<O> id(final ToLongFunction<O> source, final ToLongFunction<O> target, final String typestr)  {return id(PropertyAdapters.wrap("id", source, target), typestr);}

    public GeffPropertyWriter<O> add(final String identifier, final ToByteFunction<O> supplier)    {return add(identifier, supplier, null);}
    public GeffPropertyWriter<O> add(final String identifier, final ToShortFunction<O> supplier)   {return add(identifier, supplier, null);}
    public GeffPropertyWriter<O> add(final String identifier, final ToIntFunction<O> supplier)     {return add(identifier, supplier, null);}
    public GeffPropertyWriter<O> add(final String identifier, final ToLongFunction<O> supplier)    {return add(identifier, supplier, null);}
    public GeffPropertyWriter<O> add(final String identifier, final ToFloatFunction<O> supplier)   {return add(identifier, supplier, null);}
    public GeffPropertyWriter<O> add(final String identifier, final ToDoubleFunction<O> supplier)  {return add(identifier, supplier, null);}
    public GeffPropertyWriter<O> add(final String identifier, final ToBooleanFunction<O> supplier) {return add(identifier, supplier, null);}
    public GeffPropertyWriter<O> add(final String identifier, final ToStringFunction<O> supplier)  {return add(new StringAsVarLengthPropertyAdapter<O>(PropertyAdapters.wrap(identifier, supplier)));}

    public GeffPropertyWriter<O> add(final String identifier, final ToByteFunction<O> supplier, final String typestr)    {return add(PropertyAdapters.wrap(identifier, supplier), typestr);}
    public GeffPropertyWriter<O> add(final String identifier, final ToShortFunction<O> supplier, final String typestr)   {return add(PropertyAdapters.wrap(identifier, supplier), typestr);}
    public GeffPropertyWriter<O> add(final String identifier, final ToIntFunction<O> supplier, final String typestr)     {return add(PropertyAdapters.wrap(identifier, supplier), typestr);}
    public GeffPropertyWriter<O> add(final String identifier, final ToLongFunction<O> supplier, final String typestr)    {return add(PropertyAdapters.wrap(identifier, supplier), typestr);}
    public GeffPropertyWriter<O> add(final String identifier, final ToFloatFunction<O> supplier, final String typestr)   {return add(PropertyAdapters.wrap(identifier, supplier), typestr);}
    public GeffPropertyWriter<O> add(final String identifier, final ToDoubleFunction<O> supplier, final String typestr)  {return add(PropertyAdapters.wrap(identifier, supplier), typestr);}
    public GeffPropertyWriter<O> add(final String identifier, final ToBooleanFunction<O> supplier, final String typestr) {return add(PropertyAdapters.wrap(identifier, supplier), typestr);}

    public GeffPropertyWriter<O> add(final String identifier, final ToMaybeByteFunction<O> supplier)    {return add(identifier, supplier, null);}
    public GeffPropertyWriter<O> add(final String identifier, final ToMaybeShortFunction<O> supplier)   {return add(identifier, supplier, null);}
    public GeffPropertyWriter<O> add(final String identifier, final ToMaybeIntFunction<O> supplier)     {return add(identifier, supplier, null);}
    public GeffPropertyWriter<O> add(final String identifier, final ToMaybeLongFunction<O> supplier)    {return add(identifier, supplier, null);}
    public GeffPropertyWriter<O> add(final String identifier, final ToMaybeFloatFunction<O> supplier)   {return add(identifier, supplier, null);}
    public GeffPropertyWriter<O> add(final String identifier, final ToMaybeDoubleFunction<O> supplier)  {return add(identifier, supplier, null);}
    public GeffPropertyWriter<O> add(final String identifier, final ToMaybeBooleanFunction<O> supplier) {return add(identifier, supplier, null);}
    public GeffPropertyWriter<O> add(final String identifier, final ToMaybeStringFunction<O> supplier)  {return add(new StringAsVarLengthPropertyAdapter<O>(PropertyAdapters.wrap(identifier, supplier)));}

    public GeffPropertyWriter<O> add(final String identifier, final ToMaybeByteFunction<O> supplier, final String typestr)    {return add(PropertyAdapters.wrap(identifier, supplier), typestr);}
    public GeffPropertyWriter<O> add(final String identifier, final ToMaybeShortFunction<O> supplier, final String typestr)   {return add(PropertyAdapters.wrap(identifier, supplier), typestr);}
    public GeffPropertyWriter<O> add(final String identifier, final ToMaybeIntFunction<O> supplier, final String typestr)     {return add(PropertyAdapters.wrap(identifier, supplier), typestr);}
    public GeffPropertyWriter<O> add(final String identifier, final ToMaybeLongFunction<O> supplier, final String typestr)    {return add(PropertyAdapters.wrap(identifier, supplier), typestr);}
    public GeffPropertyWriter<O> add(final String identifier, final ToMaybeFloatFunction<O> supplier, final String typestr)   {return add(PropertyAdapters.wrap(identifier, supplier), typestr);}
    public GeffPropertyWriter<O> add(final String identifier, final ToMaybeDoubleFunction<O> supplier, final String typestr)  {return add(PropertyAdapters.wrap(identifier, supplier), typestr);}
    public GeffPropertyWriter<O> add(final String identifier, final ToMaybeBooleanFunction<O> supplier, final String typestr) {return add(PropertyAdapters.wrap(identifier, supplier), typestr);}

    public GeffPropertyWriter<O> add(final String identifier, final ToByteArrayFunction<O> supplier)    {return add(identifier, supplier, null);}
    public GeffPropertyWriter<O> add(final String identifier, final ToShortArrayFunction<O> supplier)   {return add(identifier, supplier, null);}
    public GeffPropertyWriter<O> add(final String identifier, final ToIntArrayFunction<O> supplier)     {return add(identifier, supplier, null);}
    public GeffPropertyWriter<O> add(final String identifier, final ToLongArrayFunction<O> supplier)    {return add(identifier, supplier, null);}
    public GeffPropertyWriter<O> add(final String identifier, final ToFloatArrayFunction<O> supplier)   {return add(identifier, supplier, null);}
    public GeffPropertyWriter<O> add(final String identifier, final ToDoubleArrayFunction<O> supplier)  {return add(identifier, supplier, null);}
    public GeffPropertyWriter<O> add(final String identifier, final ToBooleanArrayFunction<O> supplier) {return add(identifier, supplier, null);}

    public GeffPropertyWriter<O> add(final String identifier, final ToByteArrayFunction<O> supplier, final String typestr)    {return add(PropertyAdapters.wrap(identifier, supplier), typestr);}
    public GeffPropertyWriter<O> add(final String identifier, final ToShortArrayFunction<O> supplier, final String typestr)   {return add(PropertyAdapters.wrap(identifier, supplier), typestr);}
    public GeffPropertyWriter<O> add(final String identifier, final ToIntArrayFunction<O> supplier, final String typestr)     {return add(PropertyAdapters.wrap(identifier, supplier), typestr);}
    public GeffPropertyWriter<O> add(final String identifier, final ToLongArrayFunction<O> supplier, final String typestr)    {return add(PropertyAdapters.wrap(identifier, supplier), typestr);}
    public GeffPropertyWriter<O> add(final String identifier, final ToFloatArrayFunction<O> supplier, final String typestr)   {return add(PropertyAdapters.wrap(identifier, supplier), typestr);}
    public GeffPropertyWriter<O> add(final String identifier, final ToDoubleArrayFunction<O> supplier, final String typestr)  {return add(PropertyAdapters.wrap(identifier, supplier), typestr);}
    public GeffPropertyWriter<O> add(final String identifier, final ToBooleanArrayFunction<O> supplier, final String typestr) {return add(PropertyAdapters.wrap(identifier, supplier), typestr);}

    public GeffPropertyWriter<O> add(final String identifier, final ToByteArrayFunction<O> supplier, final int length)    {return add(identifier, supplier, length, (String) null);}
    public GeffPropertyWriter<O> add(final String identifier, final ToShortArrayFunction<O> supplier, final int length)   {return add(identifier, supplier, length, (String) null);}
    public GeffPropertyWriter<O> add(final String identifier, final ToIntArrayFunction<O> supplier, final int length)     {return add(identifier, supplier, length, (String) null);}
    public GeffPropertyWriter<O> add(final String identifier, final ToLongArrayFunction<O> supplier, final int length)    {return add(identifier, supplier, length, (String) null);}
    public GeffPropertyWriter<O> add(final String identifier, final ToFloatArrayFunction<O> supplier, final int length)   {return add(identifier, supplier, length, (String) null);}
    public GeffPropertyWriter<O> add(final String identifier, final ToDoubleArrayFunction<O> supplier, final int length)  {return add(identifier, supplier, length, (String) null);}
    public GeffPropertyWriter<O> add(final String identifier, final ToBooleanArrayFunction<O> supplier, final int length) {return add(identifier, supplier, length, (String) null);}

    public GeffPropertyWriter<O> add(final String identifier, final ToByteArrayFunction<O> supplier, final int length, final String typestr)    {return add(PropertyAdapters.wrap(identifier, supplier, length), typestr);}
    public GeffPropertyWriter<O> add(final String identifier, final ToShortArrayFunction<O> supplier, final int length, final String typestr)   {return add(PropertyAdapters.wrap(identifier, supplier, length), typestr);}
    public GeffPropertyWriter<O> add(final String identifier, final ToIntArrayFunction<O> supplier, final int length, final String typestr)     {return add(PropertyAdapters.wrap(identifier, supplier, length), typestr);}
    public GeffPropertyWriter<O> add(final String identifier, final ToLongArrayFunction<O> supplier, final int length, final String typestr)    {return add(PropertyAdapters.wrap(identifier, supplier, length), typestr);}
    public GeffPropertyWriter<O> add(final String identifier, final ToFloatArrayFunction<O> supplier, final int length, final String typestr)   {return add(PropertyAdapters.wrap(identifier, supplier, length), typestr);}
    public GeffPropertyWriter<O> add(final String identifier, final ToDoubleArrayFunction<O> supplier, final int length, final String typestr)  {return add(PropertyAdapters.wrap(identifier, supplier, length), typestr);}
    public GeffPropertyWriter<O> add(final String identifier, final ToBooleanArrayFunction<O> supplier, final int length, final String typestr) {return add(PropertyAdapters.wrap(identifier, supplier, length), typestr);}

    public GeffPropertyWriter<O> add(final String identifier, final ToMaybeByteArrayFunction<O> supplier)    {return add(identifier, supplier, null);}
    public GeffPropertyWriter<O> add(final String identifier, final ToMaybeShortArrayFunction<O> supplier)   {return add(identifier, supplier, null);}
    public GeffPropertyWriter<O> add(final String identifier, final ToMaybeIntArrayFunction<O> supplier)     {return add(identifier, supplier, null);}
    public GeffPropertyWriter<O> add(final String identifier, final ToMaybeLongArrayFunction<O> supplier)    {return add(identifier, supplier, null);}
    public GeffPropertyWriter<O> add(final String identifier, final ToMaybeFloatArrayFunction<O> supplier)   {return add(identifier, supplier, null);}
    public GeffPropertyWriter<O> add(final String identifier, final ToMaybeDoubleArrayFunction<O> supplier)  {return add(identifier, supplier, null);}
    public GeffPropertyWriter<O> add(final String identifier, final ToMaybeBooleanArrayFunction<O> supplier) {return add(identifier, supplier, null);}

    public GeffPropertyWriter<O> add(final String identifier, final ToMaybeByteArrayFunction<O> supplier, final String typestr)    {return add(PropertyAdapters.wrap(identifier, supplier), typestr);}
    public GeffPropertyWriter<O> add(final String identifier, final ToMaybeShortArrayFunction<O> supplier, final String typestr)   {return add(PropertyAdapters.wrap(identifier, supplier), typestr);}
    public GeffPropertyWriter<O> add(final String identifier, final ToMaybeIntArrayFunction<O> supplier, final String typestr)     {return add(PropertyAdapters.wrap(identifier, supplier), typestr);}
    public GeffPropertyWriter<O> add(final String identifier, final ToMaybeLongArrayFunction<O> supplier, final String typestr)    {return add(PropertyAdapters.wrap(identifier, supplier), typestr);}
    public GeffPropertyWriter<O> add(final String identifier, final ToMaybeFloatArrayFunction<O> supplier, final String typestr)   {return add(PropertyAdapters.wrap(identifier, supplier), typestr);}
    public GeffPropertyWriter<O> add(final String identifier, final ToMaybeDoubleArrayFunction<O> supplier, final String typestr)  {return add(PropertyAdapters.wrap(identifier, supplier), typestr);}
    public GeffPropertyWriter<O> add(final String identifier, final ToMaybeBooleanArrayFunction<O> supplier, final String typestr) {return add(PropertyAdapters.wrap(identifier, supplier), typestr);}

    public GeffPropertyWriter<O> add(final String identifier, final ToMaybeByteArrayFunction<O> supplier, final int length)    {return add(identifier, supplier, length, (String) null);}
    public GeffPropertyWriter<O> add(final String identifier, final ToMaybeShortArrayFunction<O> supplier, final int length)   {return add(identifier, supplier, length, (String) null);}
    public GeffPropertyWriter<O> add(final String identifier, final ToMaybeIntArrayFunction<O> supplier, final int length)     {return add(identifier, supplier, length, (String) null);}
    public GeffPropertyWriter<O> add(final String identifier, final ToMaybeLongArrayFunction<O> supplier, final int length)    {return add(identifier, supplier, length, (String) null);}
    public GeffPropertyWriter<O> add(final String identifier, final ToMaybeFloatArrayFunction<O> supplier, final int length)   {return add(identifier, supplier, length, (String) null);}
    public GeffPropertyWriter<O> add(final String identifier, final ToMaybeDoubleArrayFunction<O> supplier, final int length)  {return add(identifier, supplier, length, (String) null);}
    public GeffPropertyWriter<O> add(final String identifier, final ToMaybeBooleanArrayFunction<O> supplier, final int length) {return add(identifier, supplier, length, (String) null);}

    public GeffPropertyWriter<O> add(final String identifier, final ToMaybeByteArrayFunction<O> supplier, final int length, final String typestr)    {return add(PropertyAdapters.wrap(identifier, supplier, length), typestr);}
    public GeffPropertyWriter<O> add(final String identifier, final ToMaybeShortArrayFunction<O> supplier, final int length, final String typestr)   {return add(PropertyAdapters.wrap(identifier, supplier, length), typestr);}
    public GeffPropertyWriter<O> add(final String identifier, final ToMaybeIntArrayFunction<O> supplier, final int length, final String typestr)     {return add(PropertyAdapters.wrap(identifier, supplier, length), typestr);}
    public GeffPropertyWriter<O> add(final String identifier, final ToMaybeLongArrayFunction<O> supplier, final int length, final String typestr)    {return add(PropertyAdapters.wrap(identifier, supplier, length), typestr);}
    public GeffPropertyWriter<O> add(final String identifier, final ToMaybeFloatArrayFunction<O> supplier, final int length, final String typestr)   {return add(PropertyAdapters.wrap(identifier, supplier, length), typestr);}
    public GeffPropertyWriter<O> add(final String identifier, final ToMaybeDoubleArrayFunction<O> supplier, final int length, final String typestr)  {return add(PropertyAdapters.wrap(identifier, supplier, length), typestr);}
    public GeffPropertyWriter<O> add(final String identifier, final ToMaybeBooleanArrayFunction<O> supplier, final int length, final String typestr) {return add(PropertyAdapters.wrap(identifier, supplier, length), typestr);}

    // n-dimensional var-length: flat array accessor + per-element dims function.

    public GeffPropertyWriter<O> add(final String identifier, final ToByteArrayFunction<O> supplier, final int numDimensions, final ToLongArrayFunction<O> dims)    {return add(PropertyAdapters.wrap(identifier, supplier, numDimensions, dims));}
    public GeffPropertyWriter<O> add(final String identifier, final ToShortArrayFunction<O> supplier, final int numDimensions, final ToLongArrayFunction<O> dims)   {return add(PropertyAdapters.wrap(identifier, supplier, numDimensions, dims));}
    public GeffPropertyWriter<O> add(final String identifier, final ToIntArrayFunction<O> supplier, final int numDimensions, final ToLongArrayFunction<O> dims)     {return add(PropertyAdapters.wrap(identifier, supplier, numDimensions, dims));}
    public GeffPropertyWriter<O> add(final String identifier, final ToLongArrayFunction<O> supplier, final int numDimensions, final ToLongArrayFunction<O> dims)    {return add(PropertyAdapters.wrap(identifier, supplier, numDimensions, dims));}
    public GeffPropertyWriter<O> add(final String identifier, final ToFloatArrayFunction<O> supplier, final int numDimensions, final ToLongArrayFunction<O> dims)   {return add(PropertyAdapters.wrap(identifier, supplier, numDimensions, dims));}
    public GeffPropertyWriter<O> add(final String identifier, final ToDoubleArrayFunction<O> supplier, final int numDimensions, final ToLongArrayFunction<O> dims)  {return add(PropertyAdapters.wrap(identifier, supplier, numDimensions, dims));}
    public GeffPropertyWriter<O> add(final String identifier, final ToBooleanArrayFunction<O> supplier, final int numDimensions, final ToLongArrayFunction<O> dims) {return add(PropertyAdapters.wrap(identifier, supplier, numDimensions, dims));}

    public GeffPropertyWriter<O> add(final String identifier, final ToByteArrayFunction<O> supplier, final int numDimensions, final ToLongArrayFunction<O> dims, final String typestr)    {return add(PropertyAdapters.wrap(identifier, supplier, numDimensions, dims), typestr);}
    public GeffPropertyWriter<O> add(final String identifier, final ToShortArrayFunction<O> supplier, final int numDimensions, final ToLongArrayFunction<O> dims, final String typestr)   {return add(PropertyAdapters.wrap(identifier, supplier, numDimensions, dims), typestr);}
    public GeffPropertyWriter<O> add(final String identifier, final ToIntArrayFunction<O> supplier, final int numDimensions, final ToLongArrayFunction<O> dims, final String typestr)     {return add(PropertyAdapters.wrap(identifier, supplier, numDimensions, dims), typestr);}
    public GeffPropertyWriter<O> add(final String identifier, final ToLongArrayFunction<O> supplier, final int numDimensions, final ToLongArrayFunction<O> dims, final String typestr)    {return add(PropertyAdapters.wrap(identifier, supplier, numDimensions, dims), typestr);}
    public GeffPropertyWriter<O> add(final String identifier, final ToFloatArrayFunction<O> supplier, final int numDimensions, final ToLongArrayFunction<O> dims, final String typestr)   {return add(PropertyAdapters.wrap(identifier, supplier, numDimensions, dims), typestr);}
    public GeffPropertyWriter<O> add(final String identifier, final ToDoubleArrayFunction<O> supplier, final int numDimensions, final ToLongArrayFunction<O> dims, final String typestr)  {return add(PropertyAdapters.wrap(identifier, supplier, numDimensions, dims), typestr);}
    public GeffPropertyWriter<O> add(final String identifier, final ToBooleanArrayFunction<O> supplier, final int numDimensions, final ToLongArrayFunction<O> dims, final String typestr) {return add(PropertyAdapters.wrap(identifier, supplier, numDimensions, dims), typestr);}

    public GeffPropertyWriter<O> add(final String identifier, final ToMaybeByteArrayFunction<O> supplier, final int numDimensions, final ToLongArrayFunction<O> dims)    {return add(PropertyAdapters.wrap(identifier, supplier, numDimensions, dims));}
    public GeffPropertyWriter<O> add(final String identifier, final ToMaybeShortArrayFunction<O> supplier, final int numDimensions, final ToLongArrayFunction<O> dims)   {return add(PropertyAdapters.wrap(identifier, supplier, numDimensions, dims));}
    public GeffPropertyWriter<O> add(final String identifier, final ToMaybeIntArrayFunction<O> supplier, final int numDimensions, final ToLongArrayFunction<O> dims)     {return add(PropertyAdapters.wrap(identifier, supplier, numDimensions, dims));}
    public GeffPropertyWriter<O> add(final String identifier, final ToMaybeLongArrayFunction<O> supplier, final int numDimensions, final ToLongArrayFunction<O> dims)    {return add(PropertyAdapters.wrap(identifier, supplier, numDimensions, dims));}
    public GeffPropertyWriter<O> add(final String identifier, final ToMaybeFloatArrayFunction<O> supplier, final int numDimensions, final ToLongArrayFunction<O> dims)   {return add(PropertyAdapters.wrap(identifier, supplier, numDimensions, dims));}
    public GeffPropertyWriter<O> add(final String identifier, final ToMaybeDoubleArrayFunction<O> supplier, final int numDimensions, final ToLongArrayFunction<O> dims)  {return add(PropertyAdapters.wrap(identifier, supplier, numDimensions, dims));}
    public GeffPropertyWriter<O> add(final String identifier, final ToMaybeBooleanArrayFunction<O> supplier, final int numDimensions, final ToLongArrayFunction<O> dims) {return add(PropertyAdapters.wrap(identifier, supplier, numDimensions, dims));}

    public GeffPropertyWriter<O> add(final String identifier, final ToMaybeByteArrayFunction<O> supplier, final int numDimensions, final ToLongArrayFunction<O> dims, final String typestr)    {return add(PropertyAdapters.wrap(identifier, supplier, numDimensions, dims), typestr);}
    public GeffPropertyWriter<O> add(final String identifier, final ToMaybeShortArrayFunction<O> supplier, final int numDimensions, final ToLongArrayFunction<O> dims, final String typestr)   {return add(PropertyAdapters.wrap(identifier, supplier, numDimensions, dims), typestr);}
    public GeffPropertyWriter<O> add(final String identifier, final ToMaybeIntArrayFunction<O> supplier, final int numDimensions, final ToLongArrayFunction<O> dims, final String typestr)     {return add(PropertyAdapters.wrap(identifier, supplier, numDimensions, dims), typestr);}
    public GeffPropertyWriter<O> add(final String identifier, final ToMaybeLongArrayFunction<O> supplier, final int numDimensions, final ToLongArrayFunction<O> dims, final String typestr)    {return add(PropertyAdapters.wrap(identifier, supplier, numDimensions, dims), typestr);}
    public GeffPropertyWriter<O> add(final String identifier, final ToMaybeFloatArrayFunction<O> supplier, final int numDimensions, final ToLongArrayFunction<O> dims, final String typestr)   {return add(PropertyAdapters.wrap(identifier, supplier, numDimensions, dims), typestr);}
    public GeffPropertyWriter<O> add(final String identifier, final ToMaybeDoubleArrayFunction<O> supplier, final int numDimensions, final ToLongArrayFunction<O> dims, final String typestr)  {return add(PropertyAdapters.wrap(identifier, supplier, numDimensions, dims), typestr);}
    public GeffPropertyWriter<O> add(final String identifier, final ToMaybeBooleanArrayFunction<O> supplier, final int numDimensions, final ToLongArrayFunction<O> dims, final String typestr) {return add(PropertyAdapters.wrap(identifier, supplier, numDimensions, dims), typestr);}

    // ------------------------------------------------------------------------
    // Mesh facade
    // ------------------------------------------------------------------------

    /** Identifier of the mesh vertices property created by {@link #addMesh}. */
    public static final String MESH_VERTICES_PROP = "mesh_vertices";

    /** Identifier of the mesh triangles property created by {@link #addMesh}. */
    public static final String MESH_TRIANGLES_PROP = "mesh_triangles";

    /** Identifier of the mesh vertex normals property created by {@link #addMesh}. */
    public static final String MESH_VERTEX_NORMALS_PROP = "mesh_vertex_normals";

    /** Identifier of the mesh triangle normals property created by {@link #addMesh}. */
    public static final String MESH_TRIANGLE_NORMALS_PROP = "mesh_triangle_normals";

    /**
     * The DType of the mesh triangles property: the mesh specification
     * requires signed 64-bit integers, while the default DType of a
     * {@code long[]} accessor would be unsigned.
     */
    private static final String MESH_TRIANGLES_DTYPE = "<i8";

    /**
	 * Register a mesh for writing, following the geff mesh specification. The
	 * mesh properties are registered as 2D var-length properties with canonical
	 * names ({@link #MESH_VERTICES_PROP} etc.), with per-element dims derived
	 * from the accessors ({@code (V, 3)} for vertices and normals,
	 * {@code (T, 3)} for triangles) and the triangles DType forced to
	 * {@code <i8} as the specification requires. The returned
	 * {@link MeshMetadata} names the properties; the client attaches it to its
	 * {@code GeffMetadata} ({@code setMesh}) and writes the metadata itself, as
	 * this writer never writes geff metadata.
	 * <p>
	 * Per the mesh specification, meshes define 3D shapes: each element's
	 * vertices accessor must return the interleaved x, y, z coordinates of V
	 * vertices ({@code V*3} values), its triangles accessor the {@code T*3}
	 * vertex indices of T triangles. An element whose accessors return a
	 * missing {@code Maybe} simply has no mesh; all mesh properties must be
	 * missing together for such elements (checked at write time, along with the
	 * other mesh rules: at least 3 vertices, at least 1 triangle, triangle
	 * indices in bounds and distinct, normals matching the shape of their
	 * reference arrays).
	 * <p>
	 * Example:
	 *
	 * <pre>{@code
	 * GeffPropertyWriter< Spot > writer = new GeffPropertyWriter<>( spots, NODE ).id( Spot::id, "<u8" );
	 * MeshMetadata mesh = writer.addMesh( Spot::meshVertices, Spot::meshTriangles, Spot::meshVertexNormals, null );
	 * writer.write( n5 );
	 * metadata.setMesh( mesh );
	 * GeffMetadata.writeToZarr( metadata, path );
	 * }</pre>
	 *
	 * @param vertices
	 *            accessor returning the per-element vertices array ({@code
	 *            MaybeFloatArray} or a missing one); must not be {@code null}
	 * @param triangles
	 *            accessor returning the per-element triangle indices array;
	 *            must not be {@code null}
	 * @param vertexNormals
	 *            accessor returning the per-element vertex normals array, or
	 *            {@code null} to not register vertex normals at all
	 * @param triangleNormals
	 *            accessor returning the per-element triangle normals array, or
	 *            {@code null} to not register triangle normals at all
	 * @return the {@code MeshMetadata} to attach to the graph's
	 *         {@code GeffMetadata}
	 */
    public MeshMetadata addMesh(
            final ToMaybeFloatArrayFunction<O> vertices,
            final ToMaybeLongArrayFunction<O> triangles,
            final ToMaybeFloatArrayFunction<O> vertexNormals,
            final ToMaybeFloatArrayFunction<O> triangleNormals )
    {
		if ( elementType == ElementType.EDGE )
			throw new IllegalArgumentException( "Meshes are node properties: a mesh cannot be registered on an edge writer." );
        if ( vertices == null )
            throw new IllegalArgumentException( "The mesh vertices accessor must not be null." );
        if ( triangles == null )
            throw new IllegalArgumentException( "The mesh triangles accessor must not be null." );

        add( MESH_VERTICES_PROP, vertices, 2, o -> new long[] { maybeFloatLength( vertices.apply( o ) ) / 3, 3 }, null );
        add( MESH_TRIANGLES_PROP, triangles, 2, o -> new long[] { maybeLongLength( triangles.apply( o ) ) / 3, 3 }, MESH_TRIANGLES_DTYPE );
        if ( vertexNormals != null )
            add( MESH_VERTEX_NORMALS_PROP, vertexNormals, 2, o -> new long[] { maybeFloatLength( vertexNormals.apply( o ) ) / 3, 3 }, null );
        if ( triangleNormals != null )
            add( MESH_TRIANGLE_NORMALS_PROP, triangleNormals, 2, o -> new long[] { maybeFloatLength( triangleNormals.apply( o ) ) / 3, 3 }, null );

        meshMetadata = new MeshMetadata( MESH_VERTICES_PROP, MESH_TRIANGLES_PROP,
                vertexNormals == null ? null : MESH_VERTEX_NORMALS_PROP,
                triangleNormals == null ? null : MESH_TRIANGLE_NORMALS_PROP );
        return meshMetadata;
    }

    /**
     * Register a mesh with vertex normals only. See {@link #addMesh(ToMaybeFloatArrayFunction,
     * ToMaybeLongArrayFunction, ToMaybeFloatArrayFunction, ToMaybeFloatArrayFunction)}.
     */
    public MeshMetadata addMesh(
            final ToMaybeFloatArrayFunction<O> vertices,
            final ToMaybeLongArrayFunction<O> triangles,
            final ToMaybeFloatArrayFunction<O> vertexNormals )
    {
        return addMesh( vertices, triangles, vertexNormals, null );
    }

    /**
     * Register a mesh without normals. See {@link #addMesh(ToMaybeFloatArrayFunction,
     * ToMaybeLongArrayFunction, ToMaybeFloatArrayFunction, ToMaybeFloatArrayFunction)}.
     */
    public MeshMetadata addMesh(
            final ToMaybeFloatArrayFunction<O> vertices,
            final ToMaybeLongArrayFunction<O> triangles )
    {
        return addMesh( vertices, triangles, null, null );
    }

    /**
     * {@code double} flavor of {@link #addMesh(ToMaybeFloatArrayFunction,
     * ToMaybeLongArrayFunction, ToMaybeFloatArrayFunction, ToMaybeFloatArrayFunction)}:
     * the properties are stored with a float64 DType instead of float32.
     */
    public MeshMetadata addMesh(
            final ToMaybeDoubleArrayFunction<O> vertices,
            final ToMaybeLongArrayFunction<O> triangles,
            final ToMaybeDoubleArrayFunction<O> vertexNormals,
            final ToMaybeDoubleArrayFunction<O> triangleNormals )
    {
        if ( vertices == null )
            throw new IllegalArgumentException( "The mesh vertices accessor must not be null." );
        if ( triangles == null )
            throw new IllegalArgumentException( "The mesh triangles accessor must not be null." );

        add( MESH_VERTICES_PROP, vertices, 2, o -> new long[] { maybeDoubleLength( vertices.apply( o ) ) / 3, 3 }, null );
        add( MESH_TRIANGLES_PROP, triangles, 2, o -> new long[] { maybeLongLength( triangles.apply( o ) ) / 3, 3 }, MESH_TRIANGLES_DTYPE );
        if ( vertexNormals != null )
            add( MESH_VERTEX_NORMALS_PROP, vertexNormals, 2, o -> new long[] { maybeDoubleLength( vertexNormals.apply( o ) ) / 3, 3 }, null );
        if ( triangleNormals != null )
            add( MESH_TRIANGLE_NORMALS_PROP, triangleNormals, 2, o -> new long[] { maybeDoubleLength( triangleNormals.apply( o ) ) / 3, 3 }, null );

        meshMetadata = new MeshMetadata( MESH_VERTICES_PROP, MESH_TRIANGLES_PROP,
                vertexNormals == null ? null : MESH_VERTEX_NORMALS_PROP,
                triangleNormals == null ? null : MESH_TRIANGLE_NORMALS_PROP );
        return meshMetadata;
    }

    /**
     * Register a mesh with vertex normals only. See {@link #addMesh(ToMaybeDoubleArrayFunction,
     * ToMaybeLongArrayFunction, ToMaybeDoubleArrayFunction, ToMaybeDoubleArrayFunction)}.
     */
    public MeshMetadata addMesh(
            final ToMaybeDoubleArrayFunction<O> vertices,
            final ToMaybeLongArrayFunction<O> triangles,
            final ToMaybeDoubleArrayFunction<O> vertexNormals )
    {
        return addMesh( vertices, triangles, vertexNormals, null );
    }

    /**
     * Register a mesh without normals. See {@link #addMesh(ToMaybeDoubleArrayFunction,
     * ToMaybeLongArrayFunction, ToMaybeDoubleArrayFunction, ToMaybeDoubleArrayFunction)}.
     */
    public MeshMetadata addMesh(
            final ToMaybeDoubleArrayFunction<O> vertices,
            final ToMaybeLongArrayFunction<O> triangles )
    {
        return addMesh( vertices, triangles, null, null );
    }

    private static long maybeFloatLength( final MaybeFloatArray a )
    {
        return a == null || !a.isPresent() ? 0 : a.get().length;
    }

    private static long maybeDoubleLength( final MaybeDoubleArray a )
    {
        return a == null || !a.isPresent() ? 0 : a.get().length;
    }

    private static long maybeLongLength( final MaybeLongArray a )
    {
        return a == null || !a.isPresent() ? 0 : a.get().length;
    }

    /**
     * Returns a {@link GeffMetadata.Builder} pre-filled with what this writer
     * knows about the graph it wrote:
     * <ul>
     * <li>the {@code geff_version}, set to {@link GeffMetadata#SPEC_VERSION},
     * the version of the specification this library implements;</li>
     * <li>the graph directedness, set to {@code true} by default — amend it
     * with {@link GeffMetadata.Builder#directed(boolean)} if the graph is
     * undirected;</li>
     * <li>the {@code node_props_metadata} (or {@code edge_props_metadata})
     * manifest built from the registered properties: their identifiers, the
     * effective {@code dtype} (the requested typestr if any, the default one
     * otherwise) and their var-length flag;</li>
     * <li>the {@code mesh} specification registered with {@link #addMesh},
     * if it was called.</li>
     * </ul>
     * The client completes the graph-level settings (axes, units, property
     * names and descriptions, display hints, ...) on the returned builder and
     * writes the metadata itself; {@link GeffMetadata.Builder#build()} then
     * enforces all cross-field consistency checks (e.g. the mesh
     * specification against the manifest and the axes). This writer never
     * writes geff metadata itself.
     * <p>
     * The manifest is derived from the registered properties, so the entries
     * cannot drift from the datasets this writer writes. Property metadata
     * that only the client knows (units, human names, descriptions) is left
     * unset; set it on the returned {@link PropMetadata} objects before
     * {@link GeffMetadata.Builder#build()} if needed.
     *
     * @return the pre-filled {@link GeffMetadata.Builder}.
     * @throws IllegalStateException
     *             if no id property was set.
     */
    public GeffMetadata.Builder newMetadataBuilder()
    {
        return newMetadataBuilder( GeffMetadata.builder( GeffMetadata.SPEC_VERSION, true ) );
    }

    /**
     * Fills the specified {@link GeffMetadata.Builder} with what this writer
     * knows about the graph it wrote: the property manifest for this writer's
     * element type ({@code node_props_metadata} or {@code edge_props_metadata})
     * and the mesh specification registered with {@link #addMesh}, if it was
     * called. Graph-level settings already set on the builder ({@code
     * geff_version}, directedness, axes, ...) are left untouched, so several
     * writers can be composed onto the same builder:
     *
     * <pre>{@code
     * GeffMetadata metadata = GeffMetadata.builder()
     *         .directed( false )
     *         .fillFrom( nodeWriter )
     *         .fillFrom( edgeWriter )
     *         .build();
     * }</pre>
     *
     * @param builder
     *            the builder to fill; the manifest replaces whatever value it
     *            holds for this writer's element type.
     * @return the same builder, for chaining.
     * @throws IllegalStateException
     *             if no id property was set.
     * @see #newMetadataBuilder()
     */
    public GeffMetadata.Builder newMetadataBuilder( final GeffMetadata.Builder builder )
    {
        if ( id == null )
            throw new IllegalStateException( "No id property set" );

        final Map< String, PropMetadata > manifest = new LinkedHashMap<>();
        for ( int i = 0; i < props.size(); i++ )
        {
            final GeffProperty< ? > prop = props.get( i );
            final DType dType = propsDTypes.get( i ) != null
                    ? propsDTypes.get( i )
                    : IoUtils.defaultDType( Cast.unchecked( prop.type() ) );
            manifest.put( prop.identifier(), new PropMetadata( prop.identifier(), IoUtils.specDTypeName( dType ), prop.isVarlength(), null, null, null ) );
        }
        if ( elementType == ElementType.EDGE )
            builder.edgeProps( manifest );
        else
            builder.nodeProps( manifest );

        if ( meshMetadata != null )
            builder.mesh( meshMetadata );

        return builder;
    }

    /**
     * Harvest properties and return as {@code GeffProperties}.
     */
    public GeffProperties createGeffProperties() {

        if (id == null)
            throw new IllegalStateException("No id property set");

        collectPropertyValues();
        return new GeffProperties(elementType, id, props);
    }

    /**
     * Harvest properties and write to geff hierarchy.
     * (Assuming no compression, no chunking, and geff hierarchy at container root.)
     *
     * @param n5 the {@code N5Writer}
     */
    public void write(final N5Writer n5) {
        write(n5, null, 0, null);
    }

    /**
     * Harvest properties and write to geff hierarchy.
     * (Assuming geff hierarchy is at container root.)
     *
     * @param n5                  the {@code N5Writer}
     * @param optionalCompression compression to use (or {@code null} for no compression)
     * @param chunkSize           if {@code >0}, the chunk size in the slowest-moving
     *                            dimension (last dimension in imglib2 convention, first dimension in numpy
     *                            convention)
     */
    public void write(
            final N5Writer n5,
            final Compression optionalCompression,
            final int chunkSize) {
        write(n5, optionalCompression, chunkSize, null);
    }

    /**
     * Harvest properties and write to geff hierarchy.
     *
     * @param n5                  the {@code N5Writer}
     * @param optionalCompression compression to use (or {@code null} for no compression)
     * @param chunkSize           if {@code >0}, the chunk size in the slowest-moving
     *                            dimension (last dimension in imglib2 convention, first dimension in numpy
     *                            convention)
     * @param geffGroup           path to the geff hierarchy (relative to container root)
     */
    public void write(
            final N5Writer n5,
            final Compression optionalCompression,
            final int chunkSize,
            final String geffGroup) {

        if (id == null)
            throw new IllegalStateException("No id property set");

        collectPropertyValues();

        // Fail eagerly on malformed mesh data before anything is written.
        if (meshMetadata != null)
            GeffValidator.validateMesh(meshMetadata, 3, new GeffProperties(elementType, id, props));

        final Compression compression = optionalCompression != null ? optionalCompression : new RawCompression();
        IoUtils.writeProperty(n5, Cast.unchecked(id), DatasetPaths.ofId(elementType, geffGroup), idDType, compression, chunkSize);
        for (int i = 0; i < props.size(); i++) {
            final GeffProperty<?> prop = props.get(i);
            final DType dType = propsDTypes.get(i);
            IoUtils.writeProperty(n5, Cast.unchecked(prop), DatasetPaths.ofProperty(prop, elementType, geffGroup), dType, compression, chunkSize);
        }
    }



    private <T extends Type<T>> GeffPropertyWriter<O> add(final PropertyAdapter<O, T> propertyAdapter) {
        return add(propertyAdapter, null);
    }

    private <T extends Type<T>> GeffPropertyWriter<O> add(final PropertyAdapter<O, T> propertyAdapter, final String typestr) {
        final GeffPropertyType propertyType = propertyAdapter.propertyType();
        final String identifier = propertyAdapter.identifier();
        final GeffProperty<T> property = WritableProperties.createProperty(identifier, propertyType, numElements, elementIndex);

        setters.add(obj -> property.set(propertyAdapter.adapt(obj)));
        props.add(property);
        propsDTypes.add(verifyDType(typestr, property));
        return this;
    }

    private <T extends IntegerType<T>> GeffPropertyWriter<O> id(final PropertyAdapter<O, T> propertyAdapter, final String typestr) {
        final GeffPropertyType propertyType = propertyAdapter.propertyType();
        final String identifier = propertyAdapter.identifier();
        final GeffProperty<T> property = WritableProperties.createProperty(identifier, propertyType, numElements, elementIndex);

        setters.add(obj -> property.set(propertyAdapter.adapt(obj)));
        id = property;
        idDType = verifyDType(typestr, property);
        return this;
    }

    private static DType verifyDType(final String typestr, final GeffProperty<?> prop) {
        if (typestr == null)
            return null;
        final DType dType = new DType(typestr, null);
        if (unsigned(dType.getDataType()) != unsigned(N5Utils.dataType(Cast.unchecked(prop.type())))) {
            throw new IllegalArgumentException("DataType mismatch: requested \"" + typestr + "\" for " + prop.type().getClass().getSimpleName() + " property");
        }
        return dType;
    }

    private static DataType unsigned(final DataType dataType) {
        switch (dataType) {
            case INT8:
                return DataType.UINT8;
            case INT16:
                return DataType.UINT16;
            case INT32:
                return DataType.UINT32;
            case INT64:
                return DataType.UINT64;
            default:
                return dataType;
        }
    }

    // iterate objects and fill properties
    private void collectPropertyValues() {
        int i = 0;
        for (final O obj : objects) {
            elementIndex.set(i++);
            for (final Consumer<O> setter : setters)
                setter.accept(obj);
        }
    }

    /**
     * Create {@code GeffProperty} instances backed by {@code ArrayImg}s that
     * act as intermediate {@link ImgBacked} storage. (These can be written to
     * Zarr directly and are used by {@code GeffPropertyWriter} to harvest
     * client properties.)
     */
    static class WritableProperties {

        static <T extends Type<T>> GeffProperty<T> createProperty(final String identifier, final GeffPropertyType propertyType, final long numElements, final ElementIndex sharedElementIndex) {
            final int n = propertyType.numDimensions();
            final RandomAccessibleInterval<BitType> propertyMissing = propertyType.isOptional() ? arrayImg(BitType.class, numElements) : null;
            if (propertyType.isVarLength()) {
                final RandomAccessibleInterval<UnsignedLongType> propertyValues = arrayImg(UnsignedLongType.class, n + 1, numElements);
                final VarLengthData<T> propertyData = varLengthData(propertyType.type());
                return new VarLengthWriteProperty<>(identifier, propertyValues, propertyData, propertyMissing, sharedElementIndex);
            } else {
                final long[] dimensions = Arrays.copyOf(propertyType.dimensions().dimensionsAsLongArray(), n + 1);
                dimensions[n] = numElements;
                final RandomAccessibleInterval<T> propertyValues = arrayImg(propertyType.type(), dimensions);
                return new FixedLengthProperty<>(identifier, propertyValues, propertyMissing, sharedElementIndex);
            }
        }

        private static <T, N extends NativeType<N>> RandomAccessibleInterval<T> arrayImg(final Class<?> type, final long... dimensions) {
            /*
             * imglib2 does not allow zero-length dimensions, but zero-length
             * properties are valid: a geff file may contain no nodes or edges
             * at all (the reference python implementation writes "nodes/ids"
             * with shape [0] for an empty graph). Allocate a backing image
             * with the zero dimensions clamped to 1, and expose a zero-length
             * view of it. No element is ever accessed on a zero-length
             * property: harvesting iterates the (empty) object collection, and
             * the write path creates the zero-length dataset without writing
             * data to it.
             */
            final long[] backing = dimensions.clone();
            boolean clamped = false;
            for (int i = 0; i < backing.length; i++) {
                if (backing[i] == 0) {
                    backing[i] = 1;
                    clamped = true;
                }
            }
            final RandomAccessibleInterval<T> img = Cast.unchecked(new ArrayImgFactory<>(WritableProperties.<N>instance(type)).create(backing));
            return clamped ? Views.interval(img, new FinalInterval(dimensions)) : img;
        }

        private static <T, N extends NativeType<N>> VarLengthData<T> varLengthData(final Class<?> type) {
            return Cast.unchecked(new VarLengthDataImpl<>(WritableProperties.<N>instance(type)));
        }

        @SuppressWarnings("unchecked")
        private static <T extends NativeType<T>> T instance(final Class<?> type) {
            if (type == UnsignedByteType.class)
                return (T) new UnsignedByteType();
            else if (type == ByteType.class)
                return (T) new ByteType();
            else if (type == UnsignedShortType.class)
                return (T) new UnsignedShortType();
            else if (type == ShortType.class)
                return (T) new ShortType();
            else if (type == UnsignedIntType.class)
                return (T) new UnsignedIntType();
            else if (type == IntType.class)
                return (T) new IntType();
            else if (type == UnsignedLongType.class)
                return (T) new UnsignedLongType();
            else if (type == LongType.class)
                return (T) new LongType();
            else if (type == FloatType.class)
                return (T) new FloatType();
            else if (type == DoubleType.class)
                return (T) new DoubleType();
            else if (type == BitType.class)
                return (T) new BitType();
            throw new UnsupportedOperationException(
                    "Unsupported property type " + type.getName()
                            + ". Supported types are ByteType, UnsignedByteType, ShortType, UnsignedShortType, "
                            + "IntType, UnsignedIntType, LongType, UnsignedLongType, FloatType, DoubleType and BitType. "
                            + "Convert the property to one of these types before writing, e.g. with GeffProperty.convert().");
        }
    }
}
