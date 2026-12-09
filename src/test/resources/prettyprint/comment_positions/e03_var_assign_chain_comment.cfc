component {
	function f() {
		var x = a
			.b() // KEEP103 after b
			.c();
	}
}
