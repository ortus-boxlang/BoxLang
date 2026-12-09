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

import java.math.BigDecimal;
import java.math.MathContext;
import java.time.DateTimeException;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
import java.time.zone.ZoneRulesException;
import java.util.concurrent.TimeUnit;

import javax.management.InvalidAttributeValueException;

import ortus.boxlang.runtime.context.IBoxContext;
import ortus.boxlang.runtime.dynamic.casters.BigDecimalCaster;
import ortus.boxlang.runtime.dynamic.casters.DateTimeCaster;
import ortus.boxlang.runtime.dynamic.casters.LongCaster;
import ortus.boxlang.runtime.dynamic.casters.NumberCaster;
import ortus.boxlang.runtime.dynamic.casters.StringCaster;
import ortus.boxlang.runtime.types.DateTime;
import ortus.boxlang.runtime.types.exceptions.BoxRuntimeException;
import ortus.boxlang.runtime.util.RegexBuilder;

/**
 * We represent a static date/time helper class that assists with time units on date/time conversions
 * It doesn't hold any date/time information.
 *
 * <ul>
 * <li><a href="https://docs.oracle.com/en/java/javase/17/docs/api/java.base/java/time/ChronoUnit.html">Java.time.ChronoUnit</a>
 * <li><a href="https://docs.oracle.com/en/java/javase/17/docs/api/java.base/java/time/ZoneId.html">Java.time.ZoneId</a>
 * <li><a href="https://docs.oracle.com/en/java/javase/17/docs/api/java.base/java/time/ZoneOffset.html">Java.time.ZoneOffset</a>
 * <li><a href="https://docs.oracle.com/en/java/javase/17/docs/api/java.base/java/time/Instant.html">Java.time.Instant</a>
 * </ul>
 */
public class DateTimeHelper {

	public static final DateTimeFormatter	ISO_DATE_FORMATTER			= DateTimeFormatter.ISO_LOCAL_DATE_TIME;
	public static final DateTimeFormatter	ISO_DATE_ONLY				= DateTimeFormatter.ofPattern( "yyyy-MM-dd" );

	public static final double				MILLIS_TO_DAYS_MULTIPLIER	= 1.1574074074074e-8;
	public static final double				DAYS_TO_MILLIS_MULTIPLIER	= 8.64e+7;

	/**
	 * Get the current date/time as a Java LocalDateTime object in the system timezone
	 *
	 * @return Right now as a Java LocalDateTime object
	 */
	public static LocalDateTime now() {
		return now( getSystemTimezone() );
	}

	/**
	 * Get the current date/time as a Java LocalDateTime object in the passed timezone
	 *
	 * @param timezone The timezone to use when converting the date/time as a string
	 *
	 * @return Right now as a Java LocalDateTime object
	 */
	public static LocalDateTime now( ZoneId timezone ) {
		return LocalDateTime.now( timezone );
	}

	/**
	 * Get the current date/time as a Java LocalDateTime object in the passed timezone
	 *
	 * @param timezone The timezone to use when converting the date/time as a string
	 *
	 * @return Right now as a Java LocalDateTime object
	 */
	public static LocalDateTime now( String timezone ) {
		return now( ZoneId.of( timezone ) );
	}

	/**
	 * Convert any legacy java.util.Date or string date/time object to a Java instant temporal object
	 *
	 * @param target The date/time or string object representing the date/time
	 *
	 * @throws IllegalArgumentException If the target is not a string or java.util.Date
	 *
	 * @return A Java temporal object as java.time.Instant
	 */
	public static Instant toInstant( Object target ) throws IllegalArgumentException {
		if ( target instanceof String castedTarget ) {
			return Instant.parse( castedTarget );
		} else if ( target instanceof java.util.Date castedTarget ) {
			return castedTarget.toInstant();
		} else {
			throw new IllegalArgumentException( "Unsupported date/time" );
		}
	}

	/**
	 * Convert any legacy java.util.Date or string date/time object to the new Java.time.LocalDateTime class so we can use them as Temporal objects
	 *
	 * @param target   The java.util.Date or string object representing the date/time
	 *
	 * @param timezone If passed, we will use this timezone to build the temporal object. Else we default to UTC
	 *
	 * @return A Java temporal object as java.time.LocalDateTime
	 *
	 * @throws DateTimeException  - if the zone ID has an invalid format
	 * @throws ZoneRulesException - if the zone ID is a region ID that cannot be found
	 */
	public static LocalDateTime toLocalDateTime( Object target, ZoneId timezone ) {
		return toInstant( target )
		    .atZone( timezone == null ? ZoneOffset.UTC : timezone )
		    .toLocalDateTime();
	}

	/**
	 * Convert any legacy java.util.Date or string date/time object to the new Java.time.LocalDateTime class so we can use them as Temporal objects
	 *
	 * @param target   The java.util.Date or string object representing the date/time
	 * @param timezone The timezone to use when converting the date/time as a string
	 *
	 * @return A Java temporal object as java.time.LocalDateTime
	 */
	public static LocalDateTime toLocalDateTime( Object target, String timezone ) {
		return toLocalDateTime( target, timezone == null || timezone.length() == 0 ? null : ZoneId.of( timezone ) );
	}

	/**
	 * Convert any legacy java.util.Date or string date/time object to the new Java.time.LocalDateTime class so we can use them as Temporal objects
	 * using the UTC timezone as default
	 *
	 * @param target The java.util.Date or string object representing the date/time
	 *
	 * @return A Java temporal object as java.time.LocalDateTime
	 *
	 * @throws DateTimeException  - if the zone ID has an invalid format
	 * @throws ZoneRulesException - if the zone ID is a region ID that cannot be found
	 */
	public static LocalDateTime toLocalDateTime( Object target ) {
		return toLocalDateTime( target, ZoneOffset.UTC );
	}

	/**
	 * Convert an incoming ISO-8601 formatted string to a Java LocalDateTime object
	 *
	 * @param target The ISO-8601 formatted string
	 *
	 * @return a java LocalDateTime object
	 */
	public static LocalDateTime parse( String target ) {
		return LocalDateTime.parse( target, ISO_DATE_FORMATTER );
	}

	/**
	 * Convert any legacy java.util.Date or string date/time object to the new Java.time.LocalDate class so we can use them as Temporal objects
	 *
	 * @param target   The java.util.Date date/time or string object representing the date/time
	 * @param timezone If passed, we will use this timezone to build the temporal object. Else we default to UTC
	 *
	 * @return A Java temporal object as java.time.LocalDate
	 *
	 * @throws DateTimeException  - if the zone ID has an invalid format
	 * @throws ZoneRulesException - if the zone ID is a region ID that cannot be found
	 */
	public static LocalDate toLocalDate( Object target, ZoneId timezone ) {
		return toInstant( target )
		    .atZone( timezone == null ? ZoneOffset.UTC : timezone )
		    .toLocalDate();
	}

	/**
	 * Convert any legacy java.util.Date or string date/time object to the new Java.time.LocalDate class so we can use them as Temporal objects
	 *
	 * @param target   The java.util.Date date/time or string object representing the date/time
	 * @param timezone If passed, we will use this timezone to build the temporal object. Else we default to UTC
	 *
	 * @return A Java temporal object as java.time.LocalDate
	 *
	 * @throws DateTimeException  - if the zone ID has an invalid format
	 * @throws ZoneRulesException - if the zone ID is a region ID that cannot be found
	 */
	public static LocalDate toLocalDate( Object target, String timezone ) {
		return toLocalDate( target, timezone == null || timezone.length() == 0 ? null : ZoneId.of( timezone ) );
	}

	/**
	 * Convert any legacy java.util.Date or string date/time object to the new Java.time.LocalDate class so we can use them as Temporal objects.
	 * Using the UTC timezone as default
	 *
	 * @param target The java.util.Date date/time or string object representing the date/time
	 *
	 * @return A Java temporal object as java.time.LocalDate
	 *
	 * @throws DateTimeException  - if the zone ID has an invalid format
	 * @throws ZoneRulesException - if the zone ID is a region ID that cannot be found
	 */
	public static LocalDate toLocalDate( Object target ) {
		return toLocalDate( target, ZoneOffset.UTC );
	}

	/**
	 * Get the Java Zone ID of the passed in timezone identifier string
	 *
	 * <ul>
	 * <li><a href="https://docs.oracle.com/en/java/javase/17/docs/api/java.base/java/time/ZoneId.html">Java.time.ZoneId</a></li>
	 * </ul>
	 *
	 * @param timezone The String timezone identifier
	 *
	 * @return Java Timezone java.time.ZoneId
	 *
	 * @throws DateTimeException  - if the zone ID has an invalid format
	 * @throws ZoneRulesException - if the zone ID is a region ID that cannot be found
	 */
	public static ZoneId getTimezone( String timezone ) {
		return ZoneId.of( timezone );
	}

	/**
	 * This queries TimeZone.getDefault() to find the default time-zone and converts it to a ZoneId. If the system default time-zone is changed, then the
	 * result of this method will also change.
	 *
	 * <ul>
	 * <li><a href="https://docs.oracle.com/en/java/javase/17/docs/api/java.base/java/time/ZoneId.html">Java.time.ZoneId</a></li>
	 * </ul>
	 *
	 * @return Java Timezone java.time.ZoneId
	 */
	public static ZoneId getSystemTimezone() {
		return ZoneId.systemDefault();
	}

	/**
	 * Generate an iso8601 formatted string from an incoming date/time object
	 *
	 * @param dateTime The input datetime or if not passed, the current date/time
	 * @param toUTC    By default, we convert all times to UTC for standardization
	 */
	public static String getIsoTime( LocalDateTime dateTime, boolean toUTC ) {
		return dateTime.atZone( toUTC ? ZoneOffset.UTC : getSystemTimezone() ).format( ISO_DATE_FORMATTER );
	}

	/**
	 * Generate an iso8601 formatted string from an incoming date/time object
	 *
	 * @param dateTime The input datetime or if not passed, the current date/time
	 *
	 * @return The iso8601 formatted string
	 */
	public static String getIsoTime( LocalDateTime dateTime ) {
		return getIsoTime( dateTime, true );
	}

	/**
	 * Determines the number of days in a month.
	 *
	 * @param now The date/time to use to determine the number of days in the month
	 *
	 * @return The number of days in the month
	 */
	public static int daysInMonth( LocalDateTime now ) {
		// Use the real length for this date: Month.maxLength() is 29 for every February
		return now.toLocalDate().lengthOfMonth();
	}

	/**
	 * Determines the number of days in the current month
	 *
	 * @return The number of days in the month
	 */
	public static int daysInMonth() {
		return daysInMonth( now() );
	}

	/**
	 * This utility method gives us the first business day of the month in Java format
	 *
	 * @param time     The specific time using 24 hour format => HH:mm, defaults to midnight
	 * @param addMonth Boolean to specify adding a month to today's date
	 * @param now      The date to use as the starting point, defaults to now()
	 *
	 * @return The first business day of the month
	 */
	public static LocalDateTime getFirstBusinessDayOfTheMonth( String time, Boolean addMonth, LocalDateTime now ) {
		// Adding a month?
		if ( addMonth ) {
			now = now.plusMonths( 1 );
		}
		// First day of the month
		LocalDateTime firstDay = now.with( TemporalAdjusters.firstDayOfMonth() );
		// First business day of the month: Mon-Fri. Saturday => +2 (Monday), Sunday => +1 (Monday)
		if ( firstDay.getDayOfWeek() == DayOfWeek.SATURDAY ) {
			firstDay = firstDay.plusDays( 2 );
		} else if ( firstDay.getDayOfWeek() == DayOfWeek.SUNDAY ) {
			firstDay = firstDay.plusDays( 1 );
		}
		return firstDay
		    // Specific Time
		    .withHour( Integer.parseInt( time.split( ":" )[ 0 ] ) )
		    .withMinute( Integer.parseInt( time.split( ":" )[ 1 ] ) )
		    .withSecond( 0 );
	}

	/**
	 * This utility method gives us the first business day of the month in Java format
	 *
	 * @param time     The specific time using 24 hour format => HH:mm, defaults to midnight
	 * @param addMonth Boolean to specify adding a month to today's date
	 * @param timezone The timezone to use
	 *
	 * @return The first business day of the month
	 */
	public static LocalDateTime getFirstBusinessDayOfTheMonth( String time, Boolean addMonth, ZoneId timezone ) {
		return getFirstBusinessDayOfTheMonth( time, addMonth, DateTimeHelper.now( timezone ) );
	}

	/**
	 * This utility method gives us the first business day of the month in Java format
	 *
	 * @param timezone The timezone to use
	 *
	 * @return The first business day of the month
	 */
	public static LocalDateTime getFirstBusinessDayOfTheMonth( ZoneId timezone ) {
		return getFirstBusinessDayOfTheMonth( "00:00", false, DateTimeHelper.now( timezone ) );
	}

	/**
	 * This utility method gives us the first business day of the month in Java format
	 *
	 * @return The first business day of the month
	 */
	public static LocalDateTime getFirstBusinessDayOfTheMonth() {
		return getFirstBusinessDayOfTheMonth( "00:00", false, DateTimeHelper.now( getSystemTimezone() ) );
	}

	/**
	 * This utility method gives us the last business day of the month in Java format
	 *
	 * @param time     The specific time using 24 hour format => HH:mm, defaults to midnight
	 * @param addMonth Boolean to specify adding a month to today's date
	 * @param now      The date to use as the starting point, defaults to now()
	 *
	 * @return The last business day of the month
	 */
	public static LocalDateTime getLastBusinessDayOfTheMonth( String time, Boolean addMonth, LocalDateTime now ) {
		// Adding a month?
		if ( addMonth ) {
			now = now.plusMonths( 1 );
		}
		// Get the last day of the month
		LocalDateTime lastDay = now
		    // last business day of the month
		    .with( TemporalAdjusters.lastDayOfMonth() )
		    // Specific Time
		    .withHour( Integer.parseInt( time.split( ":" )[ 0 ] ) )
		    .withMinute( Integer.parseInt( time.split( ":" )[ 1 ] ) )
		    .withSecond( 0 );

		// Verify if on weekend
		switch ( lastDay.getDayOfWeek().getValue() ) {
			// Sunday - 2 days
			case 7 : {
				lastDay = lastDay.minusDays( 2 );
				break;
			}
			// Saturday - 1 day
			case 6 : {
				lastDay = lastDay.minusDays( 1 );
				break;
			}
			default :
				break;
		}

		return lastDay;
	}

	/**
	 * This utility method gives us the last business day of the month in Java format
	 *
	 * @param time     The specific time using 24 hour format => HH:mm, defaults to midnight
	 * @param addMonth Boolean to specify adding a month to today's date
	 * @param timezone The timezone to use
	 *
	 * @return The last business day of the month
	 */
	public static LocalDateTime getLastBusinessDayOfTheMonth( String time, Boolean addMonth, ZoneId timezone ) {
		return getLastBusinessDayOfTheMonth( time, addMonth, DateTimeHelper.now( timezone ) );
	}

	/**
	 * This utility method gives us the last business day of the month in Java format
	 *
	 * @param timezone The timezone to use
	 *
	 * @return The last business day of the month
	 */
	public static LocalDateTime getLastBusinessDayOfTheMonth( ZoneId timezone ) {
		return getLastBusinessDayOfTheMonth( "00:00", false, DateTimeHelper.now( timezone ) );
	}

	/**
	 * This utility method gives us the last business day of the month in Java format
	 *
	 * @return The last business day of the month
	 */
	public static LocalDateTime getLastBusinessDayOfTheMonth() {
		return getLastBusinessDayOfTheMonth( "00:00", false, DateTimeHelper.now( getSystemTimezone() ) );
	}

	/**
	 * This utility method gives us the next occurrence of a specific day of the month, clamping
	 * to the last day of the month when the requested day doesn't exist in it (Ex: the 31st in a
	 * 30-day month).
	 *
	 * @param day      The day of the month to target: 1-31
	 * @param time     The specific time using 24 hour format => HH:mm, defaults to midnight
	 * @param addMonth Boolean to specify adding a month to today's date
	 * @param now      The date to use as the starting point, defaults to now()
	 *
	 * @return The next occurrence of the day of the month, clamped to the month's last day if needed
	 */
	public static LocalDateTime getNextDayOfMonthOccurrence( int day, String time, Boolean addMonth, LocalDateTime now ) {
		// Adding a month?
		if ( addMonth ) {
			now = now.plusMonths( 1 );
		}
		// Clamp the requested day to the last day of the target month
		int clampedDay = Math.min( day, daysInMonth( now ) );
		return now
		    .withDayOfMonth( clampedDay )
		    // Specific Time
		    .withHour( Integer.parseInt( time.split( ":" )[ 0 ] ) )
		    .withMinute( Integer.parseInt( time.split( ":" )[ 1 ] ) )
		    .withSecond( 0 );
	}

	/**
	 * This utility method gives us the next occurrence of a specific day of the month, clamping
	 * to the last day of the month when the requested day doesn't exist in it (Ex: the 31st in a
	 * 30-day month).
	 *
	 * @param day      The day of the month to target: 1-31
	 * @param time     The specific time using 24 hour format => HH:mm, defaults to midnight
	 * @param addMonth Boolean to specify adding a month to today's date
	 * @param timezone The timezone to use
	 *
	 * @return The next occurrence of the day of the month, clamped to the month's last day if needed
	 */
	public static LocalDateTime getNextDayOfMonthOccurrence( int day, String time, Boolean addMonth, ZoneId timezone ) {
		return getNextDayOfMonthOccurrence( day, time, addMonth, DateTimeHelper.now( timezone ) );
	}

	/**
	 * Validates an incoming string to adhere to HH: mm while allowing a user to simply enter an hour value
	 *
	 * @param time The time to validate
	 *
	 * @return The validated time
	 *
	 * @throws InvalidAttributeValueException
	 */
	public static String validateTime( String time ) throws InvalidAttributeValueException {
		if ( RegexBuilder.of( time, RegexBuilder.TWENTY_FOUR_HOUR_TIME ).matches() ) {
			return time;
		}

		// Do we have only hours? Then it is HH:00
		if ( !time.contains( ":" ) && RegexBuilder.of( time + ":00", RegexBuilder.TWENTY_FOUR_HOUR_TIME ).matches() ) {
			return time + ":00";
		}

		throw new InvalidAttributeValueException( "Invalid time representation (" + time + "). Time is represented in 24 hour minute format => HH:mm" );
	}

	/**
	 * Converts the name of a time unit, as a scheduled task is given it, to a Java TimeUnit.
	 * The name is case insensitive and may be singular or plural: "second", "Seconds" and "SECONDS" are the same unit.
	 *
	 * @param unit The name of the unit: days, hours, minutes, seconds, milliseconds, microseconds or nanoseconds
	 *
	 * @return The TimeUnit
	 *
	 * @throws BoxRuntimeException If the name is not a time unit, listing the valid ones
	 */
	public static TimeUnit parseTimeUnit( String unit ) {
		String name = unit == null ? "" : unit.trim().toLowerCase();
		if ( name.endsWith( "s" ) ) {
			name = name.substring( 0, name.length() - 1 );
		}
		return switch ( name ) {
			case "day" -> TimeUnit.DAYS;
			case "hour" -> TimeUnit.HOURS;
			case "minute" -> TimeUnit.MINUTES;
			case "second" -> TimeUnit.SECONDS;
			case "millisecond" -> TimeUnit.MILLISECONDS;
			case "microsecond" -> TimeUnit.MICROSECONDS;
			case "nanosecond" -> TimeUnit.NANOSECONDS;
			default -> throw new BoxRuntimeException(
			    "Invalid time unit [" + unit + "]. Valid units are: days, hours, minutes, seconds, milliseconds, microseconds, nanoseconds" );
		};
	}

	/**
	 * This method will convert an incoming timeout object to a Java Duration object.
	 * 
	 * @param timeout
	 * 
	 * @return
	 */
	public static Duration convertTimeoutToDuration( Object timeout ) {
		Duration timeoutDuration;
		// Duration is the default, but if not, we will use the number as fractional days
		// Which is what the cache providers expect
		if ( timeout instanceof Duration castedTimeout ) {
			timeoutDuration = castedTimeout;
		} else {
			if ( timeout instanceof BigDecimal castDecimal ) {
				BigDecimal timeoutMinutes = castDecimal.multiply( BigDecimalCaster.cast( 1440 ) );
				timeoutDuration = Duration.ofMinutes( timeoutMinutes.longValue() );
			} else if ( timeout instanceof String && StringCaster.cast( timeout ).contains( "." ) ) {
				BigDecimal	castDecimal		= BigDecimalCaster.cast( timeout );
				BigDecimal	timeoutMinutes	= castDecimal.multiply( BigDecimalCaster.cast( 1440 ) );
				timeoutDuration = Duration.ofMinutes( timeoutMinutes.longValue() );
			} else {
				timeoutDuration = Duration.ofDays( NumberCaster.cast( timeout ).longValue() );
			}
		}
		return timeoutDuration;
	}

	/**
	 * Transforms a timespan string into a Java Duration object
	 *
	 * @param timespan The timespan string to convert: days, hours, minutes, seconds
	 *
	 * @return The Java Duration object
	 */
	public static Duration timespanToDuration( String timespan ) {
		// Split the timespan
		String[] parts = timespan.split( "," );

		// Validate the timespan
		if ( parts.length != 4 ) {
			throw new IllegalArgumentException( "Invalid timespan representation (" + timespan + "). Timespan is represented in days,hours,minutes,seconds" );
		}

		// Convert the timespan
		return Duration.ofDays( Long.parseLong( parts[ 0 ] ) )
		    .plusHours( Long.parseLong( parts[ 1 ] ) )
		    .plusMinutes( Long.parseLong( parts[ 2 ] ) )
		    .plusSeconds( Long.parseLong( parts[ 3 ] ) );
	}

	/**
	 * Transforms the incoming value in the specified time unit to seconds
	 *
	 * @param value  The value to convert to seconds
	 * @param target The time unit to transform
	 *
	 * @return The time unit in seconds
	 */
	public static long timeUnitToSeconds( long value, TimeUnit target ) {
		// transform all to seconds
		switch ( target ) {
			case SECONDS :
				value = value * 60 * 60 * 24;
				break;
			case HOURS :
				value = value * 60 * 60;
				break;
			case MINUTES :
				value = value * 60;
				break;
			case MILLISECONDS :
				value = value / 1000;
				break;
			case MICROSECONDS :
				value = value / 1000000;
				break;
			case NANOSECONDS :
				value = value / 1000000000;
				break;
			default :
				break;
		}
		return value;
	}

	/**
	 * This method adds a specific amount of a TimeUnit into the incoming target LocalDateTime
	 *
	 * @param target   The target to add the amount to
	 * @param amount   The amount of time to add to the initial next run date time
	 * @param timeUnit The time unit to use for the period
	 *
	 * @return The calculated dateTime
	 */
	public static LocalDateTime dateTimeAdd( LocalDateTime target, long amount, TimeUnit timeUnit ) {
		return switch ( timeUnit ) {
			case DAYS -> {
				yield target.plusDays( amount );
			}
			case HOURS -> {
				yield target.plusHours( amount );
			}
			case MINUTES -> {
				yield target.plusMinutes( amount );
			}
			case MILLISECONDS -> {
				yield target.plusSeconds( amount / 1000 );
			}
			case MICROSECONDS -> {
				yield target.plusNanos( amount * 1000 );
			}
			case NANOSECONDS -> {
				yield target.plusNanos( amount );
			}
			default -> {
				yield target.plusSeconds( amount );
			}
		};
	}

	/**
	 * This will convert an incoming object to a time unit representation.
	 * It can be a TimeUnit or String representation of a TimeUnit
	 *
	 * @param unit The unit to convert
	 *
	 * @return A Java TimeUnit object
	 *
	 * @throws IllegalArgumentException If the unit is not a TimeUnit or a String
	 */
	public static TimeUnit toTimeUnit( Object unit ) {
		if ( unit instanceof TimeUnit castedUnit ) {
			return castedUnit;
		} else if ( unit instanceof String castedUnit ) {
			return TimeUnit.valueOf( castedUnit.toUpperCase() );
		} else {
			throw new IllegalArgumentException( "Unsupported time unit: " + unit );
		}
	}

	/**
	 * This will cast a date object and detect fractional days
	 * 
	 * @param dateRef  The date reference to cast
	 * @param timezone The timezone to use
	 * @param context  The context to use
	 */
	public static DateTime castIncludeFractionalDays( Object dateRef, ZoneId timezone, IBoxContext context ) {
		if ( dateRef instanceof BigDecimal fractionalDays ) {
			// If we have a big decimal we treat it as fractional days
			long	epochMillis	= DateTimeHelper.fractionalDaysToEpochMillis( fractionalDays );
			// Epoch millis is in UTC, so we always need to apply that timezone
			ZoneId	UTCZone		= ZoneId.of( "UTC" );
			return new DateTime( LocalDateTime.ofInstant( Instant.ofEpochMilli( epochMillis ), UTCZone ), UTCZone );
		} else {
			return DateTimeCaster.cast( dateRef, true, timezone, context );
		}
	}

	/**
	 * Take a number in milliseonds and convert it to a fractional day representation
	 * 
	 * @param millis The number of milliseconds to convert
	 */
	public static BigDecimal toFractionalDays( long millis ) {
		final BigDecimal	dayMultiplier	= BigDecimalCaster.cast( MILLIS_TO_DAYS_MULTIPLIER );
		BigDecimal			millisConverted	= BigDecimalCaster.cast( millis );
		// We only need DECIMAL32 precision here or else equality with Durations of milliseconds can fail
		return dayMultiplier.multiply( millisConverted, MathContext.DECIMAL32 );
	}

	/**
	 * Takes a big decimal number of days and converts it to milliseconds
	 * 
	 * @param days The number of fractional days to convert
	 */
	public static long fractionalDaysToEpochMillis( BigDecimal days ) {
		// We need to make sure our conversion is rounded or we may lose a millisecond or two of precision from the original in some cases
		return Math.round( days.multiply( BigDecimalCaster.cast( LongCaster.cast( DAYS_TO_MILLIS_MULTIPLIER ) ), MathUtil.getMathContext() ).doubleValue() );
	}

}
