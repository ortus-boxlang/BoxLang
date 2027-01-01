component {

	function run(){
		var cat = ormService.get(
			"Category",
			testCatID,
			true,
			{ readOnly : true }
		);
		var results = entityLoad(
			arguments.entityName,
			arguments.criteria,
			arguments.sortOrder,
			loadOptions
		);
		var test    = entityLoad( "ActiveUser", testUserID, true );
		var results = ormService.executeQuery(
			query   = "from Category where description <> 'update me' ",
			asQuery = true
		);
		return cat;
	}

}
