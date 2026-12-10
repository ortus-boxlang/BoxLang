component {
	function f() {
		x = a ? ( b ? c : d ) // KEEP306
			: e;
	}
}
