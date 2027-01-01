component {
	function f() {
		for ( var i in items ) {
			foo( i );
			// KEEP216
		}
	}
}
