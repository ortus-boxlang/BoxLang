component {
	function f() {
		for ( var i in x ) {
			foo();
		}
		// KEEP96 after loop
		bar();
	}
}
