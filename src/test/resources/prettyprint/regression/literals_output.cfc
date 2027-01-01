component {

	function run(){
		var a = [ "1", "2", "3" ];
		var b = [
			"apple",
			"banana",
			"cherry",
			"date",
			"elderberry"
		];
		var c = { name : "save", access : "public", transactional : "" };
		var d = {
			"readOnly" : arguments.readOnly,
			"asStream" : arguments.asStream
		};
		return [ a, b, c, d ];
	}

}
