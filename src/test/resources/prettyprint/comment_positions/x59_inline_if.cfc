component {
	function f() {
		if ( a ) foo(); // KEEP323
		else bar();
	}
}
