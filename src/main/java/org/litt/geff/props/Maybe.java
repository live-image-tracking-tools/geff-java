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

import java.util.NoSuchElementException;

public class Maybe< T > extends AbstractMaybe
{
	private T value;

	public Maybe()
	{
		super( false );
	}

	public Maybe( final T value )
	{
		super( value != null );
		if ( value == null )
			throw new IllegalArgumentException( "A present Maybe cannot hold null: null means the value is missing. "
					+ "Use the empty constructor for an absent value, or return null "
					+ "from a nullable accessor instead." );
		this.value = value;
	}

	/**
	 * If a value is present, returns the value, otherwise throws
	 * {@code NoSuchElementException}.
	 *
	 * @return the value described by this {@code MaybeString}
	 * @throws NoSuchElementException
	 *             if no value is present
	 */
	public T get()
	{
		if ( !isPresent() )
		{ throw new NoSuchElementException( "No value present" ); }
		return value;
	}

	void set( final T value )
	{
		if ( value == null )
			throw new IllegalArgumentException( "A present Maybe cannot hold null: null means the value is missing. "
					+ "Use the empty constructor for an absent value." );
		setPresent( true );
		this.value = value;
	}

	public static final class MaybeByte extends AbstractMaybe
	{
		private byte value;

		public MaybeByte()
		{
			super( false );
		}

		public MaybeByte( final byte value )
		{
			super( true );
			this.value = value;
		}

		/**
		 * If a value is present, returns the value, otherwise throws
		 * {@code NoSuchElementException}.
		 *
		 * @return the value described by this {@code MaybeByte}
		 * @throws NoSuchElementException
		 *             if no value is present
		 */
		public byte get()
		{
			if ( !isPresent() )
			{ throw new NoSuchElementException( "No value present" ); }
			return value;
		}

		void set( final byte value )
		{
			setPresent( true );
			this.value = value;
		}
	}

	public static final class MaybeShort extends AbstractMaybe
	{
		private short value;

		public MaybeShort()
		{
			super( false );
		}

		public MaybeShort( final short value )
		{
			super( true );
			this.value = value;
		}

		/**
		 * If a value is present, returns the value, otherwise throws
		 * {@code NoSuchElementException}.
		 *
		 * @return the value described by this {@code MaybeShort}
		 * @throws NoSuchElementException
		 *             if no value is present
		 */
		public short get()
		{
			if ( !isPresent() )
			{ throw new NoSuchElementException( "No value present" ); }
			return value;
		}

		void set( final short value )
		{
			setPresent( true );
			this.value = value;
		}
	}

	public static final class MaybeInt extends AbstractMaybe
	{
		private int value;

		public MaybeInt()
		{
			super( false );
		}

		public MaybeInt( final int value )
		{
			super( true );
			this.value = value;
		}

		/**
		 * If a value is present, returns the value, otherwise throws
		 * {@code NoSuchElementException}.
		 *
		 * @return the value described by this {@code MaybeInt}
		 * @throws NoSuchElementException
		 *             if no value is present
		 */
		public int get()
		{
			if ( !isPresent() )
			{ throw new NoSuchElementException( "No value present" ); }
			return value;
		}

		void set( final int value )
		{
			setPresent( true );
			this.value = value;
		}
	}

	public static final class MaybeLong extends AbstractMaybe
	{
		private long value;

		public MaybeLong()
		{
			super( false );
		}

		public MaybeLong( final long value )
		{
			super( true );
			this.value = value;
		}

		/**
		 * If a value is present, returns the value, otherwise throws
		 * {@code NoSuchElementException}.
		 *
		 * @return the value described by this {@code MaybeLong}
		 * @throws NoSuchElementException
		 *             if no value is present
		 */
		public long get()
		{
			if ( !isPresent() )
			{ throw new NoSuchElementException( "No value present" ); }
			return value;
		}

		void set( final long value )
		{
			setPresent( true );
			this.value = value;
		}
	}

	public static final class MaybeFloat extends AbstractMaybe
	{
		private float value;

		public MaybeFloat()
		{
			super( false );
		}

		public MaybeFloat( final float value )
		{
			super( true );
			this.value = value;
		}

		/**
		 * If a value is present, returns the value, otherwise throws
		 * {@code NoSuchElementException}.
		 *
		 * @return the value described by this {@code MaybeFloat}
		 * @throws NoSuchElementException
		 *             if no value is present
		 */
		public float get()
		{
			if ( !isPresent() )
			{ throw new NoSuchElementException( "No value present" ); }
			return value;
		}

		void set( final float value )
		{
			setPresent( true );
			this.value = value;
		}
	}

	public static final class MaybeDouble extends AbstractMaybe
	{
		private double value;

		public MaybeDouble()
		{
			super( false );
		}

		public MaybeDouble( final double value )
		{
			super( true );
			this.value = value;
		}

		/**
		 * If a value is present, returns the value, otherwise throws
		 * {@code NoSuchElementException}.
		 *
		 * @return the value described by this {@code MaybeDouble}
		 * @throws NoSuchElementException
		 *             if no value is present
		 */
		public double get()
		{
			if ( !isPresent() )
			{ throw new NoSuchElementException( "No value present" ); }
			return value;
		}

		void set( final double value )
		{
			setPresent( true );
			this.value = value;
		}
	}

	public static final class MaybeBoolean extends AbstractMaybe
	{
		private boolean value;

		public MaybeBoolean()
		{
			super( false );
		}

		public MaybeBoolean( final boolean value )
		{
			super( true );
			this.value = value;
		}

		/**
		 * If a value is present, returns the value, otherwise throws
		 * {@code NoSuchElementException}.
		 *
		 * @return the value described by this {@code MaybeBoolean}
		 * @throws NoSuchElementException
		 *             if no value is present
		 */
		public boolean get()
		{
			if ( !isPresent() )
			{ throw new NoSuchElementException( "No value present" ); }
			return value;
		}

		void set( final boolean value )
		{
			setPresent( true );
			this.value = value;
		}
	}

	public static final class MaybeString extends Maybe< String >
	{
		public MaybeString()
		{
			super();
		}

		public MaybeString( final String value )
		{
			super( value );
		}
	}

	public static final class MaybeByteArray extends Maybe< byte[] >
	{
		public MaybeByteArray()
		{
			super();
		}

		public MaybeByteArray( final byte[] value )
		{
			super( value );
		}
	}

	public static final class MaybeShortArray extends Maybe< short[] >
	{
		public MaybeShortArray()
		{
			super();
		}

		public MaybeShortArray( final short[] value )
		{
			super( value );
		}
	}

	public static final class MaybeIntArray extends Maybe< int[] >
	{
		public MaybeIntArray()
		{
			super();
		}

		public MaybeIntArray( final int[] value )
		{
			super( value );
		}
	}

	public static final class MaybeLongArray extends Maybe< long[] >
	{
		public MaybeLongArray()
		{
			super();
		}

		public MaybeLongArray( final long[] value )
		{
			super( value );
		}
	}

	public static final class MaybeFloatArray extends Maybe< float[] >
	{
		public MaybeFloatArray()
		{
			super();
		}

		public MaybeFloatArray( final float[] value )
		{
			super( value );
		}
	}

	public static final class MaybeDoubleArray extends Maybe< double[] >
	{
		public MaybeDoubleArray()
		{
			super();
		}

		public MaybeDoubleArray( final double[] value )
		{
			super( value );
		}
	}

	public static final class MaybeBooleanArray extends Maybe< boolean[] >
	{
		public MaybeBooleanArray()
		{
			super();
		}

		public MaybeBooleanArray( final boolean[] value )
		{
			super( value );
		}
	}
}
