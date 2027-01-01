component {
	function f() {
		for ( var i = 0; // KEEP218
			i < 3; i++ ) {
			foo();
		}
	}
}
