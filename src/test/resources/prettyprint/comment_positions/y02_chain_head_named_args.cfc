component {
	function f() {
		validate(
			target: rc,
			constraints: {
				email: { required: true },
				// KEEP502 about password
				password: { required: true }
			}
		)
		.onError( r => 1 )
		.onSuccess( r => 2 );
	}
}
