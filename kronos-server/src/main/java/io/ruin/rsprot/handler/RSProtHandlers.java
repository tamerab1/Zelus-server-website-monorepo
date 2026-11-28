package io.ruin.rsprot.handler;

import io.ruin.model.entity.player.Player;
import io.ruin.network.incoming.handlers.*;
import net.rsprot.protocol.game.incoming.buttons.If1Button;
import net.rsprot.protocol.game.incoming.buttons.If3Button;
import net.rsprot.protocol.game.incoming.buttons.IfButtonD;
import net.rsprot.protocol.game.incoming.buttons.IfButtonT;
import net.rsprot.protocol.game.incoming.buttons.IfSubOp;
import net.rsprot.protocol.game.incoming.friendchat.FriendChatSetRank;
import net.rsprot.protocol.game.incoming.locs.OpLocV2;
import net.rsprot.protocol.game.incoming.locs.OpLoc6;
import net.rsprot.protocol.game.incoming.locs.OpLocT;
import net.rsprot.protocol.game.incoming.messaging.MessagePrivate;
import net.rsprot.protocol.game.incoming.messaging.MessagePublic;
import net.rsprot.protocol.game.incoming.misc.client.MapBuildComplete;
import net.rsprot.protocol.game.incoming.misc.client.WindowStatus;
import net.rsprot.protocol.game.incoming.misc.user.*;
import net.rsprot.protocol.game.incoming.npcs.OpNpcV2;
import net.rsprot.protocol.game.incoming.npcs.OpNpc6;
import net.rsprot.protocol.game.incoming.npcs.OpNpcT;
import net.rsprot.protocol.game.incoming.objs.OpObjV2;
import net.rsprot.protocol.game.incoming.objs.OpObj6;
import net.rsprot.protocol.game.incoming.objs.OpObjT;
import net.rsprot.protocol.game.incoming.players.OpPlayer;
import net.rsprot.protocol.game.incoming.players.OpPlayerT;
import net.rsprot.protocol.game.incoming.resumed.*;
import net.rsprot.protocol.game.incoming.social.FriendListAdd;
import net.rsprot.protocol.game.incoming.social.FriendListDel;
import net.rsprot.protocol.game.incoming.social.IgnoreListAdd;
import net.rsprot.protocol.game.incoming.social.IgnoreListDel;
import net.rsprot.protocol.message.codec.incoming.GameMessageConsumerRepositoryBuilder;

public class RSProtHandlers {

	public static void register(GameMessageConsumerRepositoryBuilder<Player> builder) {
		builder.addListener(WindowStatus.class, new DisplayHandler());
		builder.addListener(MapBuildComplete.class, new RegionUpdateHandler());
		builder.addListener(MoveGameClick.class, io.ruin.model.activities.afk.AfkIdle.touch(new WalkHandler.Game()));
		builder.addListener(net.rsprot.protocol.game.incoming.misc.user.SetHeading.class,
			(player, msg) -> io.ruin.model.skills.sailing.Sailing.heading(player, msg.getHeading()));
		builder.addListener(MoveMinimapClick.class, io.ruin.model.activities.afk.AfkIdle.touch(new WalkHandler.Minimap()));

		builder.addListener(If3Button.class, io.ruin.model.activities.afk.AfkIdle.touch(new ActionButtonHandler.If3()));
		builder.addListener(IfSubOp.class, io.ruin.model.activities.afk.AfkIdle.touch(new ActionButtonHandler.IfSub()));
		builder.addListener(If1Button.class, io.ruin.model.activities.afk.AfkIdle.touch(new ActionButtonHandler.If1()));
		// rev 241 IF_SCRIPT_TRIGGER: an interface script's if_runscript (the omnishop's buy / examine)
		builder.addListener(net.rsprot.protocol.game.incoming.buttons.IfScriptTrigger.class, (player, msg) -> {
			try {
				if (msg.getInterfaceId() != io.ruin.model.activities.raids.tfa.Raid4Quartermaster.OMNISHOP_MAIN)
					return;
				var types = net.rsprot.protocol.game.incoming.buttons.IfScriptTrigger.ParameterTypes.Companion;
				char i = net.rsprot.protocol.game.incoming.buttons.IfScriptTrigger.ParameterTypes.INT;
				if (msg.getComponentId() == io.ruin.model.activities.raids.tfa.Raid4Quartermaster.TRIGGER_BUY) {
					var args = msg.decode(types.of(i, i, i));
					io.ruin.model.activities.raids.tfa.Raid4Quartermaster.buy(player, ((Number) args.get(0)).intValue(),
							((Number) args.get(1)).intValue(), ((Number) args.get(2)).intValue());
				} else if (msg.getComponentId() == io.ruin.model.activities.raids.tfa.Raid4Quartermaster.TRIGGER_EXAMINE) {
					var args = msg.decode(types.of(i));
					io.ruin.model.activities.raids.tfa.Raid4Quartermaster.examine(player, ((Number) args.get(0)).intValue());
				}
			} catch (Exception e) {
				org.slf4j.LoggerFactory.getLogger(RSProtHandlers.class).warn("IF_SCRIPT_TRIGGER {}: {}", msg, e.toString());
			}
		});
		builder.addListener(IfButtonD.class, io.ruin.model.activities.afk.AfkIdle.touch(new InterfaceDragHandler()));
		builder.addListener(IfButtonT.class, io.ruin.model.activities.afk.AfkIdle.touch(new InterfaceOnInterfaceHandler.OnItem()));
		builder.addListener(CloseModal.class, io.ruin.model.activities.afk.AfkIdle.touch(new CloseInterfaceHandler()));
		builder.addListener(ResumePauseButton.class, io.ruin.model.activities.afk.AfkIdle.touch(new ActionButtonHandler.DialogueResume()));

		builder.addListener(MessagePublic.class, io.ruin.model.activities.afk.AfkIdle.touch(new ChatHandler()));

		// builder.addListener(MessagePrivate.class, new FriendsHandler.Message());
		// builder.addListener(FriendListAdd.class, new FriendsHandler.FriendAdd());
		// builder.addListener(FriendListDel.class, new FriendsHandler.FriendRemove());
		// builder.addListener(IgnoreListAdd.class, new FriendsHandler.IgnoreAdd());
		// builder.addListener(IgnoreListDel.class, new FriendsHandler.IgnoreRemove());
		// builder.addListener(FriendChatSetRank.class, new FriendsHandler.Rank());

		builder.addListener(OpObjV2.class, io.ruin.model.activities.afk.AfkIdle.touch(new GroundItemActionHandler()));
		builder.addListener(OpObj6.class, new GroundItemActionHandler.Examine());

		builder.addListener(ResumePNameDialog.class, io.ruin.model.activities.afk.AfkIdle.touch(new InputHandler.Name()));
		builder.addListener(ResumePCountDialog.class, io.ruin.model.activities.afk.AfkIdle.touch(new InputHandler.Count()));
		builder.addListener(ResumePObjDialog.class, io.ruin.model.activities.afk.AfkIdle.touch(new InputHandler.Obj()));
		builder.addListener(ResumePStringDialog.class, io.ruin.model.activities.afk.AfkIdle.touch(new InputHandler.String()));

		builder.addListener(OpPlayerT.class, io.ruin.model.activities.afk.AfkIdle.touch(new InterfaceOnEntityHandler.OnPlayer()));
		builder.addListener(OpNpcT.class, io.ruin.model.activities.afk.AfkIdle.touch(new InterfaceOnEntityHandler.OnNPC()));
		builder.addListener(OpObjT.class, io.ruin.model.activities.afk.AfkIdle.touch(new InterfaceOnObjectHandler.FromInterface()));

		builder.addListener(OpNpcV2.class, io.ruin.model.activities.afk.AfkIdle.touch(new NPCActionHandler()));
		builder.addListener(OpNpc6.class, new NPCActionHandler.Examine());

		builder.addListener(OpLocV2.class, io.ruin.model.activities.afk.AfkIdle.touch(new ObjectActionHandler()));
		builder.addListener(OpLoc6.class, new ObjectActionHandler.Examine());
		builder.addListener(OpLocT.class, io.ruin.model.activities.afk.AfkIdle.touch(new InterfaceOnObjectHandler.FromInterfaceLoc()));

		builder.addListener(OpPlayer.class, io.ruin.model.activities.afk.AfkIdle.touch(new PlayerActionHandler()));

		builder.addListener(SetChatFilterSettings.class, io.ruin.model.activities.afk.AfkIdle.touch(new PrivacyHandler()));

		builder.addListener(Teleport.class, io.ruin.model.activities.afk.AfkIdle.touch(new TeleportHandler()));

		builder.addListener(ClientCheat.class, io.ruin.model.activities.afk.AfkIdle.touch(new CommandHandler()));
	}
}
