component {
	function f() {
		if ( a ) {
			if ( b ) {
				foo();
			}
			// KEEP95 end of a-block
		}
	}
}
