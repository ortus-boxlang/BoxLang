component {
	function f() {
		if (
			a( 1 ) // KEEP100 first
			||
			b( 2 ) // KEEP101 last
		) {
			foo();
		}
	}
}
