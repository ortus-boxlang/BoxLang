component {
	function f() {
		if ( a ) {
			foo();
		} // KEEP289
		else if ( b ) {
			bar();
		} // KEEP290
		else {
			baz();
		}
	}
}
