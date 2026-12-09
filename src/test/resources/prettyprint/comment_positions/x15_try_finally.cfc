component {
	function f() {
		try {
			foo();
		} finally {
			// KEEP232
			bar();
		}
	}
}
