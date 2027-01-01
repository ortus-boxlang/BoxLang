component {
	function f() {
		x = foo(
			a.b( 1 ), // KEEP93 nonlast arg
			c
		);
	}
}
