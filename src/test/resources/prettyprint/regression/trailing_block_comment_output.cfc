component {

	function a(){
		foo();
		// trailing comment
	}

	function b(){
		if ( x ) {
			foo();

			// trailing comment after a blank line
		}
		try {
			foo();
		} catch ( any e ) {
			// only a comment
		}
	}

}
