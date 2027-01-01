component {

	function run(){
		[ 1, 2 ].each( function( item ){
			foo( item );
			// keep this comment
			bar( item );
		} );
		y = z.append( [
			// first group
			"a",
			"b",
			// second group
			"c"
		] );
		command( "tokenReplace" )
			.params(
				path        = "/x/**",
				// a comment between named arguments
				token       = "a",
				replacement = "b"
			)
			.run();
	}

}
