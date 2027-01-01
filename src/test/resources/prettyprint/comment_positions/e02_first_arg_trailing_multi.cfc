component {
	function f() {
		var m = reReplaceNoCase(
			x.getToken( 1, "=" ), // KEEP102 first arg
			"^(.*)",
			"",
			"all"
		);
	}
}
