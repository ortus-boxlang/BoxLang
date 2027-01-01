package ortus.boxlang.runtime.cache.filters;

import static com.google.common.truth.Truth.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import ortus.boxlang.runtime.scopes.Key;

public class WildcardFilterTest {

	@Test
	@DisplayName( "Test apply method with wildcard pattern" )
	public void testApply() {
		WildcardFilter	filter	= new WildcardFilter( "hello*world", true );
		Key				key1	= new Key( "hello123world" );
		Key				key2	= new Key( "helloABCworld" );
		Key				key3	= new Key( "hello" );

		assertThat( filter.test( key1 ) ).isTrue();
		assertThat( filter.test( key2 ) ).isTrue();
		assertThat( filter.test( key3 ) ).isFalse();
	}

	@Test
	@DisplayName( "Test apply method with case sensitivity" )
	public void testApplyCaseSensitivity() {
		WildcardFilter	filter	= new WildcardFilter( "hello*world", false );
		Key				key1	= new Key( "hello123world" );
		Key				key2	= new Key( "helloABCworld" );
		Key				key3	= new Key( "Hello123world" );

		assertThat( filter.test( key1 ) ).isTrue();
		assertThat( filter.test( key2 ) ).isTrue();
		assertThat( filter.test( key3 ) ).isFalse();
	}

	@Test
	@DisplayName( "Test apply method with ? pattern" )
	public void testApplyQuestionMark() {
		WildcardFilter	filter	= new WildcardFilter( "lui?" );
		Key				key1	= new Key( "lui1" );
		Key				key2	= new Key( "lui2" );
		Key				key3	= new Key( "lui" );

		assertThat( filter.test( key1 ) ).isTrue();
		assertThat( filter.test( key2 ) ).isTrue();
		assertThat( filter.test( key3 ) ).isFalse();
	}

	private boolean matches( String wildcard, String key ) {
		return new WildcardFilter( wildcard, false ).test( new Key( key ) );
	}

	@Test
	@DisplayName( "A dot, bracket pair, parenthesis, plus, dollar and caret in a wildcard match themselves" )
	public void testSpecialCharactersAreLiteral() {
		assertThat( matches( "x.y", "x.y" ) ).isTrue();
		assertThat( matches( "x.y", "xzy" ) ).isFalse();
		assertThat( matches( "a(b)", "a(b)" ) ).isTrue();
		assertThat( matches( "a+b", "a+b" ) ).isTrue();
		assertThat( matches( "a+b", "aab" ) ).isFalse();
		assertThat( matches( "cost$", "cost$" ) ).isTrue();
		assertThat( matches( "a^b", "a^b" ) ).isTrue();
		assertThat( matches( "{a}|b", "{a}|b" ) ).isTrue();
		assertThat( matches( "box:*.json", "box:data.json" ) ).isTrue();
		assertThat( matches( "box:*.json", "box:data-json" ) ).isFalse();
	}

	@Test
	@DisplayName( "A character set matches one character of the set" )
	public void testCharacterSet() {
		assertThat( matches( "hello[abc]world", "helloaworld" ) ).isTrue();
		assertThat( matches( "hello[abc]world", "hellodworld" ) ).isFalse();
		assertThat( matches( "hello[a-c]world", "hellobworld" ) ).isTrue();
		assertThat( matches( "hello[a-c]world", "hellodworld" ) ).isFalse();
		assertThat( matches( "id[0-9]", "id7" ) ).isTrue();
		assertThat( matches( "id[0-9]", "id77" ) ).isFalse();
	}

	@Test
	@DisplayName( "A negated character set matches one character that is not in the set" )
	public void testNegatedCharacterSet() {
		assertThat( matches( "hello[!abc]world", "hellodworld" ) ).isTrue();
		assertThat( matches( "hello[!abc]world", "helloaworld" ) ).isFalse();
		assertThat( matches( "hello[^abc]world", "hellodworld" ) ).isTrue();
		assertThat( matches( "hello[^abc]world", "helloaworld" ) ).isFalse();
	}

	@Test
	@DisplayName( "A bracket that is not closed is a plain bracket" )
	public void testUnclosedBracket() {
		assertThat( matches( "a[b", "a[b" ) ).isTrue();
		assertThat( matches( "a[b", "ab" ) ).isFalse();
		assertThat( matches( "a[]b", "a[]b" ) ).isTrue();
	}

	@Test
	@DisplayName( "A closing bracket right after the opening one is part of the set" )
	public void testClosingBracketInSet() {
		assertThat( matches( "a[]x]b", "a]b" ) ).isTrue();
		assertThat( matches( "a[]x]b", "axb" ) ).isTrue();
		assertThat( matches( "a[]x]b", "ayb" ) ).isFalse();
	}

	@Test
	@DisplayName( "A backslash makes the next character literal" )
	public void testBackslashEscape() {
		assertThat( matches( "a\\*b", "a*b" ) ).isTrue();
		assertThat( matches( "a\\*b", "aXXb" ) ).isFalse();
		assertThat( matches( "a\\?b", "a?b" ) ).isTrue();
		assertThat( matches( "a\\?b", "axb" ) ).isFalse();
		assertThat( matches( "a\\[b]", "a[b]" ) ).isTrue();
		assertThat( matches( "a\\\\b", "a\\b" ) ).isTrue();
		assertThat( matches( "a\\", "a\\" ) ).isTrue();
	}

	@Test
	@DisplayName( "A run of stars is one star and a star can match nothing" )
	public void testStarRuns() {
		assertThat( matches( "a**b", "ab" ) ).isTrue();
		assertThat( matches( "a**b", "aXXXb" ) ).isTrue();
		assertThat( matches( "***", "anything" ) ).isTrue();
		assertThat( matches( "", "" ) ).isTrue();
		assertThat( matches( "", "x" ) ).isFalse();
	}

	@Test
	@DisplayName( "Case insensitive matching still applies to sets and literals" )
	public void testCaseInsensitiveSetAndLiteral() {
		WildcardFilter filter = new WildcardFilter( "x.y[a-c]", true );
		assertThat( filter.test( new Key( "X.YB" ) ) ).isTrue();
		assertThat( filter.test( new Key( "XzYB" ) ) ).isFalse();
	}

	@Test
	@DisplayName( "A set that is not a valid range is rejected" )
	public void testInvalidRange() {
		org.junit.jupiter.api.Assertions.assertThrows(
		    ortus.boxlang.runtime.types.exceptions.BoxValidationException.class,
		    () -> new WildcardFilter( "a[z-a]b" ) );
	}
}
