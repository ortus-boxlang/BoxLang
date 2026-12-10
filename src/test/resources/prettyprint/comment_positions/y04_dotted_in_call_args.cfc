component {
	function f() {
		foo(
			// KEEP505 before dotted
			arguments.view,
			// KEEP506 before deeper dotted
			variables.settings.name
		);
	}
}
