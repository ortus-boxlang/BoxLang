component {

	function run(){
		getController()
			.getInterceptorService()
			.listen( function( event, data ){
				events.append( data.entityName );
			}, "ORMPostNew" );
		var n = ormService
			.findAllWhere(
				entityName = "Category",
				criteria   = { category : "Training" },
				asStream   = true
			)
			.count();
		expect( r ).toBeArray().notToBeEmpty();
		variables.mockEH.$( "announceInterception", true ).$( "announce", true );
		var names = ormService
			.list( entityName = "Category" )
			.map( ( c ) => c.getCategory() )
			.toList();
		expect( () => ormService.findWhereOrFail( "Category", { category : "does-not-exist" } ) ).toThrow( "EntityNotFound" );
	}

}
