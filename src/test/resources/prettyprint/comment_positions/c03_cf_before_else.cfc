component {
	function f() {
		if ( x ) {
			foo();
		}
		// KEEP52
		else {
			bar();
		}
	}
}
