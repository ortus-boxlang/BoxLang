/**
 * [BoxLang]
 *
 * Copyright [2023] [Ortus Solutions, Corp]
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package TestCases.interop;

/**
 * Test fixture whose getters record calls so tests can verify only the requested getter runs
 */
public class GetterSideEffects {

	/** Number of times {@link #getName()} has been called. */
	public int		nameCalls		= 0;

	/** Number of times {@link #getOther()} has been called. */
	public int		otherCalls		= 0;

	/** Number of times the no-argument {@link #getValue()} has been called. */
	public int		valueCalls		= 0;

	/** Number of times {@link #getNothing()} has been called. */
	public int		nothingCalls	= 0;

	/** Number of times the {@link #getSetterValue()} / {@link #setSetterValue(String)} pair has been written. */
	public int		setterCalls		= 0;

	/** Public field that a getter of the same name also exposes; the field must win. */
	public String	dualField		= "field";

	/** Backing value for the getter and setter pair that has no public field. */
	private String	setterValue		= "start";

	/**
	 * Returns a value that also exists as the public {@link #dualField} field.
	 *
	 * @return the getter value, which must not be the value read for the key
	 */
	public String getDualField() {
		return "getter";
	}

	/**
	 * Getter with no matching no-argument overload, so the key must not exist.
	 *
	 * @param size ignored size
	 *
	 * @return the size as text
	 */
	public String getSized( int size ) {
		return String.valueOf( size );
	}

	/**
	 * Getter that always fails, used to prove an explicit read surfaces the error while keyExists does not.
	 *
	 * @return never returns
	 *
	 * @throws IllegalStateException always
	 */
	public String getBoom() {
		throw new IllegalStateException( "boom" );
	}

	/**
	 * Returns the setter-backed value.
	 *
	 * @return the current value
	 */
	public String getSetterValue() {
		return this.setterValue;
	}

	/**
	 * Writes the setter-backed value and records the write.
	 *
	 * @param value the value to store
	 */
	public void setSetterValue( String value ) {
		this.setterCalls++;
		this.setterValue = value;
	}

	/**
	 * Returns the fixture name and records the call.
	 *
	 * @return the fixture name
	 */
	public String getName() {
		this.nameCalls++;
		return "luis";
	}

	/**
	 * An unrelated getter with a side effect that must not run when another key is read.
	 *
	 * @return a sentinel value
	 */
	public String getOther() {
		this.otherCalls++;
		return "other";
	}

	/**
	 * Returns the value from the no-argument overload and records the call.
	 *
	 * @return the fixture value
	 */
	public String getValue() {
		this.valueCalls++;
		return "no-arg";
	}

	/**
	 * Overloaded getter that takes an argument and must never be chosen for key dereference.
	 *
	 * @param prefix ignored prefix
	 *
	 * @return the prefixed value
	 */
	public String getValue( String prefix ) {
		this.valueCalls += 100;
		return prefix + "arg";
	}

	/**
	 * Returns null and records the call so tests can verify null getter results stay present.
	 *
	 * @return always null
	 */
	public String getNothing() {
		this.nothingCalls++;
		return null;
	}
}
