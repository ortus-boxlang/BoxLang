component {
	function f() {
		if ( a ) {
			foo();
		} else // KEEP327
			if ( b ) { bar(); }
	}
}
