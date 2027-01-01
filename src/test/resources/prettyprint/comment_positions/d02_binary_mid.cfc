component {
	function f() {
		x = a ||
			// KEEP91 mid operand
			b;
	}
}
