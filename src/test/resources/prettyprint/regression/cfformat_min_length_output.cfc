component {

	this.constraints = {
		firstName : { required : true },
		username  : { required : true, min : 5 }
	};

	function afterAspectsLoad( event, interceptData, rc, prc ){
		var test = entityLoad( "ActiveUser", testUserID, true );
		var long = someService.doSomething(
			firstArgument  = "a first value",
			secondArgument = "a second value",
			third          = 3
		);
		return test;
	}

	function withLongParameters(
		required string firstParameter,
		required string secondParameter,
		numeric third = 3
	){
		return 1;
	}

}
