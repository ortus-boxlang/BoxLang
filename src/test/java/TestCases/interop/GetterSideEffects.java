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
 * Test fixture whose getters record calls so tests can verify only the requested getter runs.
 */
public class GetterSideEffects {

	/** Number of times {@link #getName()} has been called. */
	public int	nameCalls		= 0;

	/** Number of times {@link #getOther()} has been called. */
	public int	otherCalls		= 0;

	/** Number of times the no-argument {@link #getValue()} has been called. */
	public int	valueCalls		= 0;

	/** Number of times {@link #getNothing()} has been called. */
	public int	nothingCalls	= 0;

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
