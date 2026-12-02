package net.minevn.nlogindialog;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.nickuc.login.api.event.bungee.auth.AuthenticateEvent;
import com.nickuc.login.api.event.bungee.auth.request.LoginRequestEvent;
import com.nickuc.login.api.nLoginAPI;
import com.nickuc.login.api.types.Identity;
import net.md_5.bungee.api.chat.BaseComponent;
import net.md_5.bungee.api.chat.TextComponent;
import net.md_5.bungee.api.connection.ProxiedPlayer;
import net.md_5.bungee.api.dialog.DialogBase;
import net.md_5.bungee.api.dialog.NoticeDialog;
import net.md_5.bungee.api.dialog.action.ActionButton;
import net.md_5.bungee.api.dialog.action.CustomClickAction;
import net.md_5.bungee.api.dialog.body.DialogBody;
import net.md_5.bungee.api.dialog.body.PlainMessageBody;
import net.md_5.bungee.api.dialog.input.DialogInput;
import net.md_5.bungee.api.dialog.input.TextInput;
import net.md_5.bungee.api.event.CustomClickEvent;
import net.md_5.bungee.api.plugin.Listener;
import net.md_5.bungee.api.plugin.Plugin;
import net.md_5.bungee.event.EventHandler;

import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.List;

public class NLoginDialogPlugin extends Plugin implements Listener {

    /** Protocol của 1.21.6, bản đầu tiên có dialog. */
    private static final int DIALOG_PROTOCOL = 771;
    private static final String LOGIN_ID = "nlogindialog:login";
    private static final String REGISTER_ID = "nlogindialog:register";
    private static final String PASSWORD = "password";
    private static final String CONFIRM = "confirm";

    @Override
    public void onEnable() {
        getProxy().getPluginManager().registerListener(this, this);
    }

    @EventHandler
    public void onLoginRequest(LoginRequestEvent event) {
        ProxiedPlayer player = event.getPlayer();
        if (supportsDialog(player)) {
            getProxy().getScheduler().runAsync(this, () -> showDialog(player, null));
        }
    }

    @EventHandler
    public void onAuthenticate(AuthenticateEvent event) {
        ProxiedPlayer player = event.getPlayer();
        if (supportsDialog(player)) {
            player.clearDialog();
        }
    }

    @EventHandler
    public void onCustomClick(CustomClickEvent event) {
        String id = event.getId();
        if (!LOGIN_ID.equals(id) && !REGISTER_ID.equals(id)) {
            return;
        }
        event.setCancelled(true);
        ProxiedPlayer player = event.getPlayer();
        String password = readString(event.getData(), PASSWORD);
        String confirm = readString(event.getData(), CONFIRM);
        // API nLogin truy vấn database, không chạy trên netty thread
        getProxy().getScheduler().runAsync(this, () -> {
            if (LOGIN_ID.equals(id)) {
                handleLogin(player, password);
            } else {
                handleRegister(player, password, confirm);
            }
        });
    }

    private void handleLogin(ProxiedPlayer player, String password) {
        nLoginAPI api = nLoginAPI.getApi();
        Identity identity = Identity.ofKnownName(player.getName());
        if (api.isAuthenticated(identity)) {
            return;
        }
        boolean correct = !password.isEmpty() && api.getAccount(identity)
                .map(account -> api.comparePassword(account, password))
                .orElse(false);
        if (!correct) {
            showDialog(player, "§cSai mật khẩu.");
            return;
        }
        api.forceLogin(identity, true);
    }

    private void handleRegister(ProxiedPlayer player, String password, String confirm) {
        nLoginAPI api = nLoginAPI.getApi();
        Identity identity = Identity.ofKnownName(player.getName());
        if (api.isAuthenticated(identity)) {
            return;
        }
        if (api.getAccount(identity).isPresent()) {
            showDialog(player, null);
            return;
        }
        if (password.length() < 4) {
            showDialog(player, "§cMật khẩu phải có ít nhất 4 ký tự.");
            return;
        }
        if (!password.equals(confirm)) {
            showDialog(player, "§cMật khẩu nhập lại không khớp.");
            return;
        }
        String address = ((InetSocketAddress) player.getSocketAddress()).getAddress().getHostAddress();
        if (!api.performRegister(identity, password, address)) {
            showDialog(player, "§cĐăng ký thất bại, hãy thử lại.");
            return;
        }
        if (!api.isAuthenticated(identity)) {
            api.forceLogin(identity, true);
        }
    }

    private void showDialog(ProxiedPlayer player, String error) {
        if (!player.isConnected()) {
            return;
        }
        boolean registered = nLoginAPI.getApi().getAccount(Identity.ofKnownName(player.getName())).isPresent();

        List<DialogBody> body = new ArrayList<>();
        body.add(new PlainMessageBody(text(registered
                ? "Nhập mật khẩu để đăng nhập."
                : "Tài khoản chưa đăng ký, hãy tạo mật khẩu.")));
        if (error != null) {
            body.add(new PlainMessageBody(text(error)));
        }

        List<DialogInput> inputs = new ArrayList<>();
        inputs.add(new TextInput(PASSWORD, text("Mật khẩu")).maxLength(64));
        if (!registered) {
            inputs.add(new TextInput(CONFIRM, text("Nhập lại mật khẩu")).maxLength(64));
        }

        DialogBase base = new DialogBase(text(registered ? "Đăng nhập" : "Đăng ký"))
                .body(body)
                .inputs(inputs)
                .canCloseWithEscape(false);
        ActionButton submit = new ActionButton(
                text(registered ? "Đăng nhập" : "Đăng ký"),
                new CustomClickAction(registered ? LOGIN_ID : REGISTER_ID)
        );
        player.showDialog(new NoticeDialog(base, submit));
    }

    private static boolean supportsDialog(ProxiedPlayer player) {
        return player.getPendingConnection().getVersion() >= DIALOG_PROTOCOL;
    }

    private static String readString(JsonElement data, String key) {
        if (data == null || !data.isJsonObject()) {
            return "";
        }
        JsonObject object = data.getAsJsonObject();
        JsonElement value = object.get(key);
        return value == null || value.isJsonNull() ? "" : value.getAsString();
    }

    private static BaseComponent text(String legacy) {
        return new TextComponent(TextComponent.fromLegacy(legacy));
    }
}
