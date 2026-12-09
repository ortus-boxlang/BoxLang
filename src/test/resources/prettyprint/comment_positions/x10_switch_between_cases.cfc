component {
	function f() {
		switch ( x ) {
			case 1:
				foo();
				break;
			// KEEP222
			case 2:
				bar();
				break;
		}
	}
}
