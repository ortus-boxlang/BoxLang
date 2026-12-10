component {
	function f() {
		switch ( x ) {
			case 1:
				if ( y ) {
					foo();
				}
				// KEEP94 end case
				break;
		}
	}
}
