/**
 * [BoxLang]
 *
 * Copyright [2023] [Ortus Solutions, Corp]
 *
 * Licensed under the Apache License, Version 2.0 (the "License"); you may not use this file except in compliance with the
 * License. You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software distributed under the License is distributed on an "AS IS"
 * BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied. See the License for the specific language
 * governing permissions and limitations under the License.
 */
package ortus.boxlang.runtime.util;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.apache.commons.lang3.math.NumberUtils;

import ortus.boxlang.runtime.BoxRuntime;
import ortus.boxlang.runtime.context.IBoxContext;
import ortus.boxlang.runtime.context.RequestBoxContext;
import ortus.boxlang.runtime.dynamic.casters.BooleanCaster;
import ortus.boxlang.runtime.dynamic.casters.CastAttempt;
import ortus.boxlang.runtime.dynamic.casters.GenericCaster;
import ortus.boxlang.runtime.dynamic.casters.IntegerCaster;
import ortus.boxlang.runtime.dynamic.casters.NumberCaster;
import ortus.boxlang.runtime.dynamic.casters.StringCaster;
import ortus.boxlang.runtime.operators.GreaterThanEqual;
import ortus.boxlang.runtime.operators.LessThanEqual;
import ortus.boxlang.runtime.runnables.IClassRunnable;
import ortus.boxlang.runtime.scopes.Key;
import ortus.boxlang.runtime.types.Closure;
import ortus.boxlang.runtime.types.DateTime;
import ortus.boxlang.runtime.types.Function;
import ortus.boxlang.runtime.types.Lambda;
import ortus.boxlang.runtime.types.UDF;

/**
 * Utility class for validating user-level data types such as credit cards, postal codes, phone numbers, and URLs.
 *
 * Is not concerned with whether the data is parseable or can be converted to a given type, only whether it is in a valid format.
 */
public class ValidationUtil {

	/**
	 * Perform the Lunh algorithm to validate a credit card number.
	 * <p>
	 * Validates that the card is between 12 and 19 digits long, contains no alphabetic characters, and passes the Luhn algorithm.
	 * <p>
	 * Does not validate:
	 * <ul>
	 * <li>the existence of the card number</li>
	 * <li>the card number prefix</li>
	 * <li>whether the card number length matches the prefix. (For example, Visa card numbers can be 13, 16, or 19 characters depending on the sub
	 * brand.)</li>
	 * </ul>
	 * <p>
	 * More extensive validation is required to ensure a card number is valid, and should be performed by either the card issuer or a third-party
	 * validation library such as Apache Commons Validator.
	 *
	 * @param cardNumber String to check for a valid credit card number format.
	 *
	 * @return Boolean indicating whether the given string is a valid credit card number.
	 */
	public static boolean isValidCreditCard( String cardNumber ) {
		if ( cardNumber == null ) {
			return false;
		}
		int	shortestValidCardLength	= 12;
		int	longestValidCardLength	= 19;
		if ( cardNumber == null || !RegexBuilder.of( cardNumber, RegexBuilder.CREDIT_CARD_NUMBERS ).matches() ) {
			// cardNumber contains characters other than digit, space, or underscore
			return false;
		}
		String sanitized = RegexBuilder.of( cardNumber, RegexBuilder.NO_DIGITS ).replaceAllAndGet( "" );
		if ( sanitized.length() < shortestValidCardLength || sanitized.length() > longestValidCardLength ) {
			return false;
		}
		int		sum			= 0;
		boolean	alternate	= false;
		for ( int i = sanitized.length() - 1; i >= 0; i-- ) {
			int n = Character.getNumericValue( sanitized.charAt( i ) );
			if ( alternate ) {
				n *= 2;
				if ( n > 9 ) {
					n = ( n % 10 ) + 1;
				}
			}
			sum			+= n;
			alternate	= !alternate;
		}
		return ( sum % 10 == 0 );
	}

	/**
	 * Validates the given string is a valid integer value.
	 *
	 * @param value String or object value to check for a valid integer format. Only Integer types or strings containing ONLY digits will return true.
	 *
	 * @return Boolean indicating whether the given string is a valid integer
	 */
	public static boolean isValidInteger( Object value ) {
		// Our integer caster will cast a boolean to an integer, but I really don't think that should count here. ACF/Lucee agree here.
		if ( value instanceof Boolean ) {
			return false;
		}

		return IntegerCaster.attempt( value ).wasSuccessful();
	}

	/**
	 * Validates the given string is a valid numeric value.
	 *
	 * @param value String or object value to check for a valid numeric format, including Number types and strings containing numeric values.
	 *
	 * @return Boolean indicating whether the given string is a valid numeric value.
	 */
	public static boolean isValidNumeric( Object value ) {
		return value instanceof Number || ( value instanceof String stringVal && NumberUtils.isCreatable( stringVal ) );
	}

	/**
	 * Validates the given string is a valid Version 4 UUID - in SQL Server, this is known as a GUID.
	 * <p>
	 * <strong>Beware:</strong> This will <em>not</em> match values from <code>createUUID()</code>. For that, use {@link #isValidUUID(String)}.
	 *
	 * @param uuid String to check for a valid compatible UUID format.
	 *
	 * @return Boolean indicating whether the given string is a valid compatible UUID.
	 */
	public static boolean isValidGUID( String uuid ) {
		if ( uuid == null ) {
			return false;
		}
		return RegexBuilder.of( uuid, RegexBuilder.UUID_V4 ).matches();
	}

	/**
	 * Validates the given string is a valid compatible UUID.
	 * <p>
	 * A compat UUID is a version 4 UUID with the final hypen removed. If you want to validate a standard UUID, use {@link #isValidGUID(String)}.
	 *
	 * @param uuid String to check for a valid compatible UUID format.
	 *
	 * @return Boolean indicating whether the given string is a valid compatible UUID.
	 */
	public static boolean isValidUUID( String uuid ) {
		if ( uuid == null ) {
			return false;
		}
		return RegexBuilder.of( uuid, RegexBuilder.UUID_PATTERN ).matches();
	}

	/**
	 * Validates the given string is a valid hexadecimal string.
	 * <p>
	 * This method will validate a string that is a valid hexadecimal string, with or without a leading "0x" or "#".
	 *
	 * @param hex String to check for a valid hexadecimal format.
	 *
	 * @return Boolean indicating whether the given string is a valid hexadecimal string.
	 */
	public static boolean isValidHexString( String hex ) {
		if ( hex == null ) {
			return false;
		}
		// Remove any leading "0x" or "#" if present (common in hex notation)
		hex = hex.replaceFirst( "^(0x|#)", "" );
		return RegexBuilder.of( hex, RegexBuilder.HEX_STRING ).matches();
	}

	/**
	 * Validates a Social Security Number (SSN) in the format of 123-45-6789 or 123456789.
	 * <p>
	 * Expressly disallows certain invalid SSNs, such as 000-00-0000, 666-xx-xxxx, and 9xx-xx-xxxx, as well as a few SSNs that have been disallowed since
	 * their accidental publishing to the public.
	 *
	 * @param ssn String to check for a valid SSN format.
	 *
	 * @return Boolean indicating whether the given string is a valid SSN.
	 */
	public static boolean isValidSSN( String ssn ) {
		if ( ssn == null ) {
			return false;
		}
		return RegexBuilder.of( ssn.replace( "-", "" ).replace( " ", "" ), RegexBuilder.SSN ).matches();
	}

	/**
	 * Validates a North American Numbering Plan (NANP) telephone number. This does not support international numbers.
	 *
	 * @param phone Phone number in string format. Dash-delimited, space-delimited, or no-dash variants are all supported.
	 *
	 * @return Boolean indicating whether the given string is a valid US or North American telephone number.
	 */
	public static boolean isValidTelephone( String phone ) {
		if ( phone == null ) {
			return false;
		}
		return RegexBuilder.of( phone, RegexBuilder.TELEPHONE ).matches();
	}

	/**
	 * Validates a URL string.
	 *
	 * @param url URL in string format. Must include a scheme, such as `http`, `https`, `ftp`, or `file`.
	 *
	 * @return Boolean indicating whether the given string is a valid URL.
	 */
	public static boolean isValidURL( String url ) {
		if ( url == null ) {
			return false;
		}
		return RegexBuilder.of( url, RegexBuilder.URL ).matches();
	}

	/**
	 * Validates US-only postal codes. Matches 5-digit and 9-digit (ZIP+4) codes, with or without a space or hyphen separator.
	 * <p>
	 * <strong>Beware:</strong> This method does not check for zip code ranges or existence. For example, zip codes starting with 429 have not been
	 * assigned, and zip codes starting with 987 have been discontinued.
	 * <p>
	 * Does not support international postal codes.
	 *
	 * @param zipCode String to check for a valid zip code format.
	 *
	 * @return Boolean indicating whether the given string is a valid zip code.
	 */
	public static boolean isValidZipCode( String zipCode ) {
		if ( zipCode == null ) {
			return false;
		}
		return RegexBuilder.of( zipCode, RegexBuilder.ZIPCODE ).matches();
	}

	/**
	 * Validates a variable name is valid.
	 * <p>
	 * A valid variable name must start with a letter or underscore, and contain only letters, numbers, and underscores.
	 *
	 * @param variableName String to check for a valid variable name format.
	 *
	 * @return Boolean indicating whether the given string is a valid variable name.
	 */
	public static boolean isValidVariableName( String variableName ) {
		if ( variableName == null ) {
			return false;
		}
		return RegexBuilder.of( variableName, RegexBuilder.VALID_VARIABLENAME ).matches();
	}

	/**
	 * Verifies if the incoming object is binary or not
	 *
	 * @param value The object to check
	 */
	public static boolean isBinary( Object value ) {
		return value instanceof byte[];
	}

	/**
	 * Verifies if the incoming object is a float or not
	 *
	 * @param value The object to check
	 */
	public static boolean isFloat( Object value ) {
		if ( value == null ) {
			return false;
		}

		if ( value instanceof Float || value instanceof Double ) {
			return true;
		}

		// Can we cast to string?
		CastAttempt<String> stringAttempt = StringCaster.attempt( value );
		if ( stringAttempt.wasSuccessful() ) {
			try {
				Float.parseFloat( stringAttempt.get() );
				return true;
			} catch ( NumberFormatException e ) {
				return false;
			}
		}

		return false;
	}

	/**
	 * Verifies the incoming object is a Box Class
	 *
	 * @param value The object to check
	 */
	public static boolean isBoxClass( Object value ) {
		return value instanceof IClassRunnable;
	}

	/**
	 * Verifies the incoming object is a Function
	 *
	 * @param value The object to check
	 */
	public static boolean isFunction( Object value ) {
		return value instanceof Function;
	}

	/**
	 * Verifies the incoming object is a Function
	 *
	 * @param value The object to check
	 */
	public static boolean isUDF( Object value ) {
		return value instanceof UDF;
	}

	/**
	 * Verifies the incoming object is a Closure
	 *
	 * @param value The object to check
	 */
	public static boolean isClosure( Object value ) {
		return value instanceof Closure;
	}

	/**
	 * Verifies the incoming object is a Lambda
	 *
	 * @param value The object to check
	 */
	public static boolean isLambda( Object value ) {
		return value instanceof Lambda;
	}

	/**
	 * Verifies if the incoming object is within the
	 * incoming min and max range
	 *
	 * @param value The object to check
	 * @param min   The minimum value
	 * @param max   The maximum value
	 *
	 * @return Boolean indicating if the value is within the range
	 */
	public static boolean isValidRange( Object value, Number min, Number max ) {
		if ( value == null || min == null || max == null ) {
			return false;
		}
		CastAttempt<Number> castedValue = NumberCaster.attempt( value );
		if ( castedValue.wasSuccessful() ) {
			Number nValue = castedValue.get();
			return GreaterThanEqual.invoke( RequestBoxContext.getCurrent( BoxRuntime.getInstance().getRuntimeContext() ), nValue, min )
			    && LessThanEqual.invoke( RequestBoxContext.getCurrent( BoxRuntime.getInstance().getRuntimeContext() ), nValue, max );
		}
		return false;
	}

	/**
	 * Verifies if the incoming value matches the passed regular expression
	 *
	 * @param value The value to check
	 * @param regex The regular expression to match
	 *
	 * @return Boolean indicating if the value matches the regex
	 */
	public static boolean isValidMatch( String value, String regex ) {
		if ( value == null ) {
			return false;
		}
		return RegexBuilder.of( value, regex ).matches();
	}

	/**
	 * Verifies if the incoming value matches the passed regular expression
	 * without case-sensitivity
	 *
	 * @param value The value to check
	 * @param regex The regular expression to match
	 *
	 * @return Boolean indicating if the value matches the regex
	 */
	public static boolean isValidMatchNoCase( String value, String regex ) {
		return isValidMatch( value, "(?i)" + regex );
	}

	/**
	 * Verifies if the incoming object is a valid email address
	 *
	 * @param email The email address to validate
	 */
	public static boolean isValidEmail( String email ) {
		if ( email == null ) {
			return false;
		}
		return RegexBuilder.of( email, RegexBuilder.EMAIL ).matches();
	}

	/**
	 * Verifies that the incoming string matches
	 * the incoming regex pattern
	 *
	 * @param value   The string to validate
	 * @param pattern The regex pattern to match
	 */
	public static boolean isValidPattern( String value, String pattern ) {
		if ( value == null || pattern == null ) {
			return false;
		}
		return RegexBuilder.of( value, pattern ).matches();
	}

	/**
	 * Pattern used to validate eurodate strings in the form dd/mm/yy(yy) with an optional time component.
	 */
	private static final Pattern EURO_DATE_PATTERN = Pattern.compile(
	    "^(\\d{1,2})[/.\\-](\\d{1,2})[/.\\-](\\d{2}|\\d{4})(?:\\s+(\\d{1,2}):(\\d{2})(?::(\\d{2}))?(?:\\s*([AaPp][Mm]))?)?$"
	);

	/**
	 * Validates a value against a named type, using the type's own rules. Some types take extra arguments:
	 * <ul>
	 * <li><code>range</code> checks that the value is numeric and between <code>min</code> and <code>max</code></li>
	 * <li><code>regex</code> / <code>regular_expression</code> checks the value against <code>pattern</code> (or <code>min</code> if no pattern
	 * is given)</li>
	 * </ul>
	 * <p>
	 * Valid types: any, array, binary, boolean, class, closure, component, creditcard, date, email, eurodate, float, function, guid, hex, integer,
	 * lambda, number, numeric, query, range, regex, regular_expression, social_security_number, ssn, string, struct, telephone, time, udf, url,
	 * usdate, uuid, variablename, xml and zipcode. An unknown type throws an IllegalArgumentException, as does the regex type with no pattern.
	 *
	 * @param context The context in which validation is being performed.
	 * @param type    The type to validate the value against (case-insensitive). Null or blank defaults to any.
	 * @param value   The value to validate.
	 * @param min     Optional. The minimum value for the range type, or the pattern for the regex types when no pattern argument is given.
	 * @param max     Optional. The maximum value for the range type.
	 * @param pattern Optional. The regular expression used by the regex and regular_expression types.
	 *
	 * @return True if the value is valid for the type, false otherwise.
	 */
	public static boolean isValid( IBoxContext context, String type, Object value, Object min, Object max, Object pattern ) {
		String			normalizedType	= ( type == null || type.isBlank() ) ? "any" : type.trim();
		ValidationType	validationType	= ValidationType.fromString( normalizedType );
		String			patternString	= pattern == null ? "" : StringCaster.cast( pattern, false );

		if ( patternString == null ) {
			patternString = "";
		}

		// if the type is regex or regular_expression, but no pattern is provided, throw an error
		if ( ( validationType == ValidationType.REGEX || validationType == ValidationType.REGULAR_EXPRESSION ) && patternString.isEmpty() ) {
			// Try to get it from the `min` argument
			if ( min != null ) {
				patternString = StringCaster.cast( min, true );
			} else {
				throw new IllegalArgumentException(
				    "The pattern argument is required for the regex and regular_expression types." );
			}
		}

		return switch ( validationType ) {
			/**
			 * Implemented in GenericCaster, mostly non-string types.
			 */
			case ANY -> true;
			case ARRAY -> GenericCaster.cast( context, value, "array", false ) != null;
			// BooleanCaster will cast null to false, but we don't want null to be considered valid for the sake of this BIF.
			case BOOLEAN -> value != null && BooleanCaster.cast( value, false, false ) != null;
			case DATE -> GenericCaster.cast( context, value, "datetime", false ) != null;
			case FLOAT -> isFloat( value );
			case QUERY -> GenericCaster.cast( context, value, "query", false ) != null;
			case STRING -> GenericCaster.cast( context, value, "string", false ) != null;
			case STRUCT -> GenericCaster.cast( context, value, "struct", false ) != null;
			case TIME -> GenericCaster.cast( context, value, "time", false ) != null;
			case XML -> GenericCaster.cast( context, value, "xml", false ) != null;

			/**
			 * Implemented by the helper validators in this class.
			 */
			case BINARY -> isBinary( value );
			case CREDITCARD -> isValidCreditCard( castAsStringOrNull( value ) );
			case CLOSURE -> isClosure( value );
			case COMPONENT, CLASS -> isBoxClass( value );
			case GUID -> isValidGUID( castAsStringOrNull( value ) );
			case EMAIL -> isValidEmail( castAsStringOrNull( value ) );
			case EURODATE -> isValidEuroDate( value );
			case FUNCTION -> isFunction( value );
			case HEX -> isValidHexString( castAsStringOrNull( value ) );
			case INTEGER -> isValidInteger( value );
			case LAMBDA -> isLambda( value );
			case NUMERIC, NUMBER -> isValidNumeric( value );
			case RANGE -> isValidRangeValues( value, min, max );
			case REGEX, REGULAR_EXPRESSION -> isValidPattern( castAsStringOrNull( value ), patternString );
			case SSN, SOCIAL_SECURITY_NUMBER -> isValidSSN( castAsStringOrNull( value ) );
			case TELEPHONE -> isValidTelephone( castAsStringOrNull( value ) );
			case URL -> isValidURL( castAsStringOrNull( value ) );
			case UDF -> isUDF( value );
			case UUID -> isValidUUID( castAsStringOrNull( value ) ) || isValidGUID( castAsStringOrNull( value ) );
			case VARIABLENAME -> isValidVariableName( castAsStringOrNull( value ) );
			case USDATE -> isValidUSDate( value );
			case ZIPCODE -> isValidZipCode( castAsStringOrNull( value ) );

			default -> throw new IllegalArgumentException(
			    "Invalid type: " + validationType + ". Valid types are: " + Arrays.toString( ValidationType.toArray() ) );
		};
	}

	/**
	 * Validates a value against a named type, using the type's own rules without any extra arguments.
	 *
	 * @param context The context in which validation is being performed.
	 * @param type    The type to validate the value against (case-insensitive). Null or blank defaults to any.
	 * @param value   The value to validate.
	 *
	 * @return True if the value is valid for the type, false otherwise.
	 */
	public static boolean isValid( IBoxContext context, String type, Object value ) {
		return isValid( context, type, value, null, null, null );
	}

	/**
	 * Validates a value as a numeric range. Returns false when the value or either bound is missing or not numeric.
	 *
	 * @param value The value to check.
	 * @param min   The minimum value of the range.
	 * @param max   The maximum value of the range.
	 *
	 * @return True if the value is numeric and within the inclusive range, false otherwise.
	 */
	private static boolean isValidRangeValues( Object value, Object min, Object max ) {
		if ( value == null || min == null || max == null ) {
			return false;
		}
		CastAttempt<Number>	minAttempt	= NumberCaster.attempt( min );
		CastAttempt<Number>	maxAttempt	= NumberCaster.attempt( max );
		if ( !minAttempt.wasSuccessful() || !maxAttempt.wasSuccessful() ) {
			return false;
		}
		return isValidRange( value, minAttempt.get(), maxAttempt.get() );
	}

	/**
	 * Helper method to validate if a value is a valid US date.
	 * Uses DateTime constructor with US locale directly to avoid common pattern precedence issues.
	 *
	 * @param value The value to test for US date validity
	 *
	 * @return True if the value is a valid US date, false otherwise
	 */
	private static boolean isValidUSDate( Object value ) {
		if ( value == null || ( value instanceof String stringValue && stringValue.isBlank() ) ) {
			return false;
		}

		// If it's already a DateTime, it's valid
		if ( value instanceof DateTime ) {
			return true;
		}

		// Don't treat pure numbers as dates
		if ( NumberCaster.attempt( value, false ).wasSuccessful() ) {
			return false;
		}

		// Try parsing with US locale using DateTime constructor directly
		// This bypasses the common pattern matching in DateTimeCaster
		try {
			String stringValue = StringCaster.cast( value, true );
			// Use the system default timezone since we're just validating date parsing
			new DateTime( stringValue, Locale.US, ZoneId.systemDefault() );
			return true;
		} catch ( Throwable e ) {
			return false;
		}
	}

	/**
	 * Validates a value as a European date. Date parts must be in day/month/year order using '/', '-', or '.' as delimiters, with an optional
	 * 24-hour or AM/PM time component.
	 *
	 * @param value The value to test for eurodate validity.
	 *
	 * @return True if the value is a valid eurodate, false otherwise.
	 */
	public static boolean isValidEuroDate( Object value ) {
		if ( value == null || ( value instanceof String stringValue && stringValue.isBlank() ) ) {
			return false;
		}

		if ( value instanceof DateTime ) {
			return true;
		}

		// Don't treat pure numbers as dates
		if ( NumberCaster.attempt( value, false ).wasSuccessful() ) {
			return false;
		}

		String stringValue = castAsStringOrNull( value );
		if ( stringValue == null ) {
			return false;
		}

		Matcher matcher = EURO_DATE_PATTERN.matcher( stringValue.trim() );
		if ( !matcher.matches() ) {
			return false;
		}

		try {
			int	day		= Integer.parseInt( matcher.group( 1 ) );
			int	month	= Integer.parseInt( matcher.group( 2 ) );
			int	year	= Integer.parseInt( matcher.group( 3 ) );
			if ( matcher.group( 3 ).length() == 2 ) {
				year += 2000;
			}
			LocalDate.of( year, month, day );

			if ( matcher.group( 4 ) != null ) {
				int		hour	= Integer.parseInt( matcher.group( 4 ) );
				int		minute	= Integer.parseInt( matcher.group( 5 ) );
				int		second	= matcher.group( 6 ) != null ? Integer.parseInt( matcher.group( 6 ) ) : 0;
				String	ampm	= matcher.group( 7 );
				if ( ampm != null ) {
					if ( hour < 1 || hour > 12 ) {
						return false;
					}
					if ( ampm.equalsIgnoreCase( "pm" ) && hour != 12 ) {
						hour += 12;
					} else if ( ampm.equalsIgnoreCase( "am" ) && hour == 12 ) {
						hour = 0;
					}
				}
				LocalTime.of( hour, minute, second );
			}
			return true;
		} catch ( Exception e ) {
			return false;
		}
	}

	/**
	 * Helper method to cast the value to a string or null if the value is null.
	 *
	 * @param value The value to cast to a string or null.
	 *
	 * @return The value as a string or null if the value is null.
	 */
	private static String castAsStringOrNull( Object value ) {
		return StringCaster.cast( value, false );
	}

	/**
	 * Enum for the various types that can be validated.
	 */
	private enum ValidationType {

		/** Any value, including null. */
		ANY( "any" ),
		/** An array value. */
		ARRAY( "array" ),
		/** A binary value. */
		BINARY( "binary" ),
		/** A boolean value. */
		BOOLEAN( "boolean" ),
		/** A Box class value. */
		CLASS( "class" ),
		/** A closure value. */
		CLOSURE( "closure" ),
		/** A Box component or class value. */
		COMPONENT( "component" ),
		/** A credit card number. */
		CREDITCARD( "creditcard" ),
		/** A date value. */
		DATE( "date" ),
		/** An email address. */
		EMAIL( "email" ),
		/** A European date value. */
		EURODATE( "eurodate" ),
		/** A floating point value. */
		FLOAT( "float" ),
		/** A function value. */
		FUNCTION( "function" ),
		/** A GUID value. */
		GUID( "guid" ),
		/** A hexadecimal string. */
		HEX( "hex" ),
		/** An integer value. */
		INTEGER( "integer" ),
		/** A lambda value. */
		LAMBDA( "lambda" ),
		/** A numeric value. */
		NUMERIC( "numeric" ),
		/** A numeric value. */
		NUMBER( "number" ),
		/** A query value. */
		QUERY( "query" ),
		/** A numeric range. */
		RANGE( "range" ),
		/** A value matching a regular expression. */
		REGEX( "regex" ),
		/** A value matching a regular expression. */
		REGULAR_EXPRESSION( "regular_expression" ),
		/** A US social security number. */
		SOCIAL_SECURITY_NUMBER( "social_security_number" ),
		/** A US social security number. */
		SSN( "ssn" ),
		/** A string value. */
		STRING( "string" ),
		/** A struct value. */
		STRUCT( "struct" ),
		/** A telephone number. */
		TELEPHONE( "telephone" ),
		/** A time value. */
		TIME( "time" ),
		/** A user defined function value. */
		UDF( "udf" ),
		/** A URL value. */
		URL( "url" ),
		/** A US formatted date. */
		USDATE( "usdate" ),
		/** A UUID value. */
		UUID( "uuid" ),
		/** A valid variable name. */
		VARIABLENAME( "variablename" ),
		/** An XML value. */
		XML( "xml" ),
		/** A US zip code. */
		ZIPCODE( "zipcode" );

		/**
		 * The key representing the type.
		 */
		private final Key key;

		/**
		 * Constructor.
		 *
		 * @param type The name of the validation type.
		 */
		ValidationType( String type ) {
			this.key = Key.of( type );
		}

		/**
		 * Returns the key representing the type.
		 *
		 * @return The key representing the type.
		 */
		public Key getKey() {
			return this.key;
		}

		/**
		 * Returns an array of all the valid type names.
		 *
		 * @return An array of all the valid type names.
		 */
		public static String[] toArray() {
			return Arrays.stream( values() )
			    .map( val -> val.key.getName() )
			    .sorted()
			    .toArray( String[]::new );
		}

		/**
		 * Validate if the incoming value is a valid validation type.
		 *
		 * @param value The key value to validate.
		 *
		 * @return True if the value is a valid validation type, false otherwise.
		 */
		public static boolean isValid( Key value ) {
			for ( ValidationType type : ValidationType.values() ) {
				if ( type.getKey().equals( value ) ) {
					return true;
				}
			}
			return false;
		}

		/**
		 * Validate if the incoming value is a valid validation type.
		 *
		 * @param value The string value to validate.
		 *
		 * @return True if the value is a valid validation type, false otherwise.
		 */
		@SuppressWarnings( "unused" )
		public static boolean isValid( String value ) {
			return isValid( Key.of( value ) );
		}

		/**
		 * Returns the ValidationType enum value from the given string.
		 *
		 * @param type The string to convert to a ValidationType enum value.
		 *
		 * @return The ValidationType enum value.
		 */
		public static ValidationType fromString( String type ) {
			try {
				return ValidationType.valueOf( type.trim().toUpperCase() );
			} catch ( IllegalArgumentException e ) {
				throw new IllegalArgumentException(
				    String.format( "Invalid type [%s], must be one of %s", type,
				        Arrays.toString( ValidationType.values() ) ) );
			}
		}

		/**
		 * Returns the valid type for the given key as a string.
		 *
		 * @return The valid type name.
		 */
		@Override
		public String toString() {
			return this.key.getName();
		}
	}

}
