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

import net.imglib2.Interval;
import net.imglib2.Point;
import net.imglib2.RandomAccess;
import net.imglib2.img.Img;
import net.imglib2.img.ImgFactory;
import net.imglib2.img.NativeImg;
import net.imglib2.img.basictypeaccess.ArrayDataAccessFactory;
import net.imglib2.img.basictypeaccess.array.ArrayDataAccess;
import net.imglib2.type.Index;
import net.imglib2.type.NativeType;
import net.imglib2.type.NativeTypeFactory;
import net.imglib2.util.Cast;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

public class VarLengthDataImpl<T extends NativeType<T>, A extends ArrayDataAccess<A>> implements NativeImg<T, A>, VarLengthData<T>
{

    private static final int CHUNK_POT = 10;
    private static final int CHUNK_SIZE = 1 << CHUNK_POT;
    private static final int CHUNK_MASK = CHUNK_SIZE - 1;

    private final Supplier<A> createChunk;
    private final List<A> chunks = new ArrayList<>();

    private final T linkedType;
    private long size;

    public VarLengthDataImpl(final T type) {
        final NativeTypeFactory<T, ? super A> typeFactory = Cast.unchecked(type.getNativeTypeFactory());
        final A access = ArrayDataAccessFactory.get( typeFactory );
        final int elementsPerChunk = (int) type.getEntitiesPerPixel().mulCeil(CHUNK_SIZE);
        createChunk = () -> access.createArray(elementsPerChunk);
        linkedType = typeFactory.createLinkedType(this);
        size = 0;
    }

    @Override
    public long size() {
        return size;
    }

    /**
     * Grow to size {@code s}.
     * Does nothing if current {@link #size()} {@code >= s}.
     */
    @Override
    public void growTo(final long s) {
        if (s <= size)
            return;
        size = s;
        final int cs = (int) ((size + CHUNK_MASK) >> CHUNK_POT);
        while (cs > chunks.size()) {
            chunks.add(createChunk.get());
        }
    }

    @SuppressWarnings("unchecked")
    @Override
    public A update(Object obj) {
        return chunks.get(((RA) obj).chunk);
    }

    @Override
    public void setLinkedType(T type) {
        throw new UnsupportedOperationException(
                "VarLengthData does not support setting the linked type. "
                        + "It is created once from the type passed to the constructor.");
    }

    @Override
    public T createLinkedType() {
        return linkedType.duplicateTypeOnSameNativeImg();
    }

    @Override
    public ImgFactory<T> factory() {
        throw new UnsupportedOperationException(
                "VarLengthData is a virtual container backed by lazily allocated chunks "
                        + "and has no ImgFactory. To copy it, iterate its elements with randomAccess().");
    }

    @Override
    public Img<T> copy() {
        throw new UnsupportedOperationException(
                "Copying a VarLengthData is not supported. "
                        + "To copy it, iterate its elements with randomAccess().");
    }

    @Override
    public long min(int d) {
        assert d == 0;
        return 0;
    }

    @Override
    public long max(int d) {
        assert d == 0;
        return size - 1;
    }

    @Override
    public RandomAccess<T> randomAccess() {
        return new RA();
    }

    @Override
    public RandomAccess<T> randomAccess(Interval interval) {
        return randomAccess();
    }

    @Override
    public int numDimensions() {
        return 1;
    }

    private class RA extends Point implements RandomAccess<T> {

        private final T type;
        private final Index typeIndex;
        private int chunk = -1;

        RA() {
            super(1);
            type = linkedType.duplicateTypeOnSameNativeImg();
            typeIndex = type.index();
        }

        @Override
        public T get() {
            final long pos = position[0];
            final int c = (int) (pos >> CHUNK_POT);
            if (chunk != c) {
                chunk = c;
                type.updateContainer(this);
            }
            typeIndex.set(CHUNK_MASK & (int) pos);
            return type;
        }

        @Override
        public T getType() {
            return type;
        }

        @Override
        public RandomAccess<T> copy() {
            final RA copy = new RA();
            copy.setPosition(this);
            return copy;
        }
    }
}
