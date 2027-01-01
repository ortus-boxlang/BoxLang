component {

	function setup(){
		variables.ormService = new cborm.models.BaseORMService();
		variables.testCatID  = "3A2C516C";
		// a comment does not end the run
		variables.link1      = {
			categoryId : "3A2C516C-41CE-41D3-A9224EA690ED1128",
			entryId    : "99fc94fd3ba7f266013bad4a8a3b0004"
		};
		variables.link2 = 2;
		x.y             = 1;

		var other = 3;
	}

}
