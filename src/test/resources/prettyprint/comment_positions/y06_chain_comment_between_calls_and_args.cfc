component {
	function f() {
		var r = qb
			.from( "x" )
			// KEEP508 filter a
			.when( a, function( q ){ q.where( 1 ); } )
			// KEEP509 filter b
			.when( b, function( q ){ q.where( 2 ); } )
			.first();
	}
}
