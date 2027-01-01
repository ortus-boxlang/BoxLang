component {
	function f() {
		x = foo( a ) // KEEP92 after operand
			|| bar( b );
	}
}
