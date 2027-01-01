component {
	function f() {
		foo( {
			a: 1,
			// KEEP501 inside the struct
			b: 2
		} )
		.bar()
		.baz();
	}
}
