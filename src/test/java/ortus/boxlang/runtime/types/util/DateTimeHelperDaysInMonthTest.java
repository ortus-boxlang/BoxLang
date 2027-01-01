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
package ortus.boxlang.runtime.types.util;

import static com.google.common.truth.Truth.assertThat;

import java.time.LocalDateTime;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class DateTimeHelperDaysInMonthTest {

	@DisplayName( "daysInMonth uses the real length of the month for the date" )
	@ParameterizedTest( name = "{0} -> {1}" )
	@CsvSource( {
	    "2025-01-10T00:00, 31",
	    "2025-02-10T00:00, 28",
	    "2026-02-10T00:00, 28",
	    "2024-02-10T00:00, 29",
	    "2028-02-29T00:00, 29",
	    "2025-04-10T00:00, 30",
	    "2025-12-31T00:00, 31"
	} )
	void testDaysInMonth( String now, int expected ) {
		assertThat( DateTimeHelper.daysInMonth( LocalDateTime.parse( now ) ) ).isEqualTo( expected );
	}

	@DisplayName( "getNextDayOfMonthOccurrence clamps to the last day of a non leap February" )
	@ParameterizedTest( name = "day {0} -> {1}" )
	@CsvSource( {
	    "28, 2025-02-28",
	    "29, 2025-02-28",
	    "30, 2025-02-28",
	    "31, 2025-02-28"
	} )
	void testNextDayOfMonthClampsInNonLeapFebruary( int day, String expectedDate ) {
		LocalDateTime result = DateTimeHelper.getNextDayOfMonthOccurrence( day, "09:00", false, LocalDateTime.parse( "2025-02-03T12:00" ) );
		assertThat( result ).isEqualTo( LocalDateTime.parse( expectedDate + "T09:00:00" ) );
	}

	@DisplayName( "getNextDayOfMonthOccurrence clamps to Feb 28 when adding a month from January" )
	@Test
	void testNextDayOfMonthAddMonth() {
		LocalDateTime result = DateTimeHelper.getNextDayOfMonthOccurrence( 31, "00:00", true, LocalDateTime.parse( "2025-01-15T12:00" ) );
		assertThat( result.toLocalDate().toString() ).isEqualTo( "2025-02-28" );
	}
}
