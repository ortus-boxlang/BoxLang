component {
	function f() {
		do {
			foo();
			// KEEP214
		} while ( x );
	}
}
