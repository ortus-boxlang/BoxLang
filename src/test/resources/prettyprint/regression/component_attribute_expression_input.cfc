component {

	function run( datasource, lockName ){
		transaction datasource=datasource {
			x = 1;
		}
		lock name=arguments.lockName type="exclusive" timeout=10 {
			y = 2;
		}
		savecontent variable="out" {
			writeOutput( "z" );
		}
	}

}
