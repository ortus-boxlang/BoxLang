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

class DateTimeHelperFirstBusinessDayTest {

	@DisplayName( "First business day is the first weekday of the month" )
	@ParameterizedTest( name = "{0} -> {1}" )
	@CsvSource( {
	    // Month starts Monday
	    "2025-09-15T10:30, 2025-09-01",
	    // Month starts Tuesday
	    "2026-12-08T10:30, 2026-12-01",
	    // Month starts Wednesday
	    "2025-10-20T10:30, 2025-10-01",
	    // Month starts Thursday
	    "2026-01-20T10:30, 2026-01-01",
	    // Month starts Friday
	    "2025-08-20T10:30, 2025-08-01",
	    // Month starts Saturday: Monday the 3rd
	    "2025-03-20T10:30, 2025-03-03",
	    // Month starts Sunday: Monday the 2nd
	    "2025-06-20T10:30, 2025-06-02"
	} )
	void testFirstBusinessDay( String now, String expectedDate ) {
		LocalDateTime result = DateTimeHelper.getFirstBusinessDayOfTheMonth( "00:00", false, LocalDateTime.parse( now ) );
		assertThat( result.toLocalDate().toString() ).isEqualTo( expectedDate );
	}

	@DisplayName( "It keeps the requested time and adds a month when asked" )
	@Test
	void testTimeAndAddMonth() {
		LocalDateTime result = DateTimeHelper.getFirstBusinessDayOfTheMonth( "09:15", true, LocalDateTime.parse( "2025-02-10T12:00:45" ) );
		// March 2025 starts on a Saturday
		assertThat( result ).isEqualTo( LocalDateTime.parse( "2025-03-03T09:15:00" ) );
	}
}
