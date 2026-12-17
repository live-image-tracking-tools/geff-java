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
package org.litt.geff.props;

import net.imglib2.Dimensions;
import net.imglib2.FinalDimensions;
import net.imglib2.Point;
import net.imglib2.RandomAccess;
import net.imglib2.RandomAccessibleInterval;
import net.imglib2.type.BooleanType;
import net.imglib2.type.Type;
import net.imglib2.type.numeric.integer.UnsignedLongType;
import net.imglib2.util.IntervalIndexer;

public class VarLengthProperty<T extends Type<T>> implements GeffProperty<T>, ImgBacked<T> {

    private final String identifier;
    private final boolean isOptional;

    private final long numElements;
    private final ElementIndex elementIndex;

    protected final RandomAccess<UnsignedLongType> valuesAccess;
    protected final RandomAccess<? extends BooleanType<?>> missingAccess;

    // dataOffset[0] is the elementIndex for which dataOffset and dataDimensions are currently configured
    // dataOffset[1] is the current offset into the data array
    private final long[] dataOffset;
    private final long[] dataDimensions;
    private final PropertyRAI<T> values;

    final RandomAccessibleInterval<UnsignedLongType> valuesRAI; // for IO
    final RandomAccessibleInterval<? extends BooleanType<?>> missingRAI; // for IO
    final RandomAccessibleInterval<T> dataRAI; // for IO

    public VarLengthProperty(
            final String identifier,
            final RandomAccessibleInterval<UnsignedLongType> propertyValues,
            final RandomAccessibleInterval<T> propertyData,
            final RandomAccessibleInterval<? extends BooleanType<?>> propertyMissing, // optional
            final ElementIndex sharedElementIndex
    ) {
        this.identifier = identifier;
        this.elementIndex = sharedElementIndex;

        numElements = propertyValues.dimension(propertyValues.numDimensions() - 1);
        valuesAccess = new PropertySlice<>(propertyValues, elementIndex).randomAccess();

        if (propertyMissing != null) {
            if (propertyMissing.numDimensions() != 1)
                throw new IllegalArgumentException("The \"missing\" array must be 1-dimensional");
            if (propertyMissing.dimension(0) != numElements)
                throw new IllegalArgumentException("The \"missing\" array must contain the same number of rows as the \"values\" array");
            final PropertySlice<? extends BooleanType<?>> missingSlice = new PropertySlice<>(propertyMissing, elementIndex);
            missingAccess = missingSlice.randomAccess();
            isOptional = true;
        } else {
            missingAccess = null;
            isOptional = false;
        }

        dataOffset = new long[]{-1, -1};
        final int numDimensions = (int) propertyValues.dimension(0) - 1;
        dataDimensions = new long[numDimensions];
        final Dimensions dimensions = FinalDimensions.wrap(dataDimensions);
        final RandomAccess<T> randomAccess = new RA(propertyData.randomAccess());
        values = new PropertyRAI<>(() -> {
            updateDataOffset(false);
            return dimensions;
        }, randomAccess);

        // keep these around for serialization ...
        valuesRAI = propertyValues;
        missingRAI = propertyMissing;
        dataRAI = propertyData;
    }

    @Override
    public String identifier() {
        return identifier;
    }

    @Override
    public boolean isVarlength() {
        return true;
    }

    @Override
    public boolean isOptional() {
        return isOptional;
    }

    @Override
    public long numElements() {
        return numElements;
    }

    @Override
    public ElementIndex elementIndex() {
        return elementIndex;
    }

    protected void updateDataOffset(final boolean forceUpdate) {
        final long index = elementIndex.get();
        final long previousIndex = dataOffset[0];
        if (previousIndex != index || forceUpdate) {
            dataOffset[0] = index;
            dataOffset[1] = valuesAccess.setPositionAndGet(0).get();
            /*
             * The shape values are stored in numpy order (slowest axis
             * first), as mandated by the geff spec: values column i+1 is the
             * size of numpy axis i. The imglib2 dimension 0 is the
             * fastest-varying one, so it corresponds to the LAST numpy axis:
             * the imglib2 dimensions are the numpy ones reversed, as
             * everywhere else when a Zarr array enters the imglib2 world
             * (e.g. N5Utils.open).
             */
            final int n = dataDimensions.length;
            for (int i = 0; i < n; i++) {
                dataDimensions[i] = valuesAccess.setPositionAndGet(n - i).get();
            }
        }
    }

    @Override
    public boolean isMissing() {
        return isOptional && missingAccess.get().get();
    }

    @Override
    public RandomAccessibleInterval<T> values() {
        return values;
    }

    @Override
    public void set(final GeffProperty<T> property) {
        throw new UnsupportedOperationException(
                "This is a read-only property. Only write properties (VarLengthWriteProperty, FixedLengthProperty) "
                        + "created by GeffPropertyWriter support set().");
    }

    @Override
    public String toString() {
        return GeffProperty.toString(this);
    }

    private class RA extends Point implements RandomAccess<T> {
        private final RandomAccess<T> dataAccess;

        RA(final RandomAccess<T> dataAccess) {
            super(dataDimensions.length);
            this.dataAccess = dataAccess;
        }

        @Override
        public T get() {
            updateDataOffset(false);
            final long index = dataOffset[1] + IntervalIndexer.positionToIndex(position, dataDimensions);
            return dataAccess.setPositionAndGet(index);
        }

        @Override
        public T getType() {
            return dataAccess.getType();
        }

        @Override
        public RA copy() {
            return new RA(dataAccess.copy());
        }
    }

    @Override
    public RandomAccessibleInterval<T> getDataRAI() {
        return dataRAI;
    }

    @Override
    public RandomAccessibleInterval<? extends BooleanType<?>> getMissingRAI() {
        return missingRAI;
    }

    @Override
    public RandomAccessibleInterval<UnsignedLongType> getIndexRAI() {
        return valuesRAI;
    }
}
