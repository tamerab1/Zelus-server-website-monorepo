package donationdeals;

import io.ruin.model.entity.player.Player;

public class DonationManager {
	protected static DailyDealHandler dailyDealHandler;
	protected static WeeklyDealHandler weeklyDealHandler;
	protected static SeasonDealHandler seasonDealHandler;

	public void loadDeals() {
		if (dailyDealHandler == null)
			dailyDealHandler = new DailyDealHandler();
		if (weeklyDealHandler == null)
			weeklyDealHandler = new WeeklyDealHandler();
		if (seasonDealHandler == null)
			seasonDealHandler = new SeasonDealHandler();

		dailyDealHandler.loadDealsFromJson(new java.io.File(io.ruin.api.utils.ServerWrapper.dataFolder, "runtime/donation_deals/daily_deals.json").getPath());
		weeklyDealHandler.loadDealsFromJson(new java.io.File(io.ruin.api.utils.ServerWrapper.dataFolder, "runtime/donation_deals/weekly_deals.json").getPath());
		seasonDealHandler.loadDealsFromJson(new java.io.File(io.ruin.api.utils.ServerWrapper.dataFolder, "runtime/donation_deals/seasonal_deals.json").getPath());
	}

	public static void shutdown() {
		dailyDealHandler.shutdown();
		weeklyDealHandler.shutdown();
	}

}
