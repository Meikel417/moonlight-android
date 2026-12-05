package com.limelight.ui.gamemenu;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import com.limelight.Game;
import com.limelight.R;
import com.limelight.binding.input.KeyboardTranslator;
import com.limelight.hub.EnergieBefehl;
import com.limelight.hub.HubDienst;
import com.limelight.binding.input.virtual_controller.VirtualController;
import com.limelight.binding.input.virtual_controller.keyboard.KeyBoardController;
import com.limelight.nvstream.NvConnection;
import com.limelight.nvstream.input.KeyboardPacket;
import com.limelight.preferences.PreferenceConfiguration;
import com.limelight.ui.BaseFragmentDialog.BaseGameMenuDialog;
import com.limelight.ui.gamemenu.bean.GameMenuQuickBean;
import com.limelight.utils.UiHelper;

import java.security.Key;
/**
 * Description
 * Date: 2024-10-20
 * Time: 16:07
 */
public class GameMenuFragment extends BaseGameMenuDialog implements View.OnClickListener{

    private void refreshMicButton() {
        if (btn_mic != null && game != null) {
            btn_mic.setBackgroundResource(game.micStatus == 0?R.drawable.ic_game_menu_btn_selector:R.drawable.ic_game_menu_btn_green_selector);
        }
    }

    private void refreshGamepadMouseButton() {
        if (btn_gamepad_mouse != null && game != null) {
            btn_gamepad_mouse.setBackgroundResource(game.isGamepadMouseModeEnabled()
                    ? R.drawable.ic_game_menu_btn_green_selector
                    : R.drawable.ic_game_menu_btn_selector);
        }
    }

    @Override
    public int getLayoutRes() {
        return R.layout.dialog_game_menu;
    }

    private Button btn_performance;

    private Button btn_game_pad;

    private Button btn_v_keyboard;

    private Button btn_gamepad_mouse;

    private Button btn_screen_move;

    private Button btn_virtual_mouse;

    private Button btn_monitor_wechsel;

    private TextView tx_title_battery;

    private Button btn_mic;

    private Game game;
    private NvConnection conn;

    @Override
    public void bindView(View v) {
        super.bindView(v);
        btn_performance=v.findViewById(R.id.btn_performance);
        btn_game_pad=v.findViewById(R.id.btn_game_pad);
        btn_v_keyboard=v.findViewById(R.id.btn_v_keyboard);
        btn_gamepad_mouse=v.findViewById(R.id.btn_gamepad_mouse);
        btn_screen_move=v.findViewById(R.id.btn_screen_move);
        btn_virtual_mouse=v.findViewById(R.id.btn_virtual_mouse);
        btn_monitor_wechsel=v.findViewById(R.id.btn_monitor_wechsel);
        if(game!=null){
            btn_performance.setBackgroundResource(game.prefConfig.enablePerfOverlay?R.drawable.ic_game_menu_btn_green_selector:R.drawable.ic_game_menu_btn_selector);
            btn_game_pad.setBackgroundResource(game.prefConfig.onscreenController?R.drawable.ic_game_menu_btn_green_selector:R.drawable.ic_game_menu_btn_selector);
            btn_v_keyboard.setBackgroundResource(game.prefConfig.enableKeyboard?R.drawable.ic_game_menu_btn_green_selector:R.drawable.ic_game_menu_btn_selector);
            btn_screen_move.setBackgroundResource(game.getScreenMoveZoom()?R.drawable.ic_game_menu_btn_green_selector:R.drawable.ic_game_menu_btn_selector);
            btn_virtual_mouse.setBackgroundResource(game.isVirtualMouseEnabled()
                    ? R.drawable.ic_game_menu_btn_green_selector
                    : R.drawable.ic_game_menu_btn_selector);
            btn_virtual_mouse.setText(game.isVirtualMouseEnabled()
                    ? R.string.game_menu_disable_virtual_mouse
                    : R.string.game_menu_enable_virtual_mouse);
            refreshGamepadMouseButton();
        }
        v.findViewById(R.id.btn_unlink).setOnClickListener(this);
        v.findViewById(R.id.btn_exit).setOnClickListener(this);
        v.findViewById(R.id.btn_swicth_screen).setOnClickListener(this);
        v.findViewById(R.id.btn_performance).setOnClickListener(this);
        v.findViewById(R.id.btn_game_pad).setOnClickListener(this);
        v.findViewById(R.id.btn_v_keyboard).setOnClickListener(this);
        v.findViewById(R.id.btn_keyboard).setOnClickListener(this);
        v.findViewById(R.id.btn_screen_move).setOnClickListener(this);
        v.findViewById(R.id.btn_gamepad_mouse).setOnClickListener(this);
        v.findViewById(R.id.bt_touch_sensitivity).setOnClickListener(this);
        v.findViewById(R.id.bt_quick_list).setOnClickListener(this);
        v.findViewById(R.id.bt_touch_list).setOnClickListener(this);
        v.findViewById(R.id.btn_soft_keyboard).setOnClickListener(this);
        v.findViewById(R.id.btn_desktop).setOnClickListener(this);
        v.findViewById(R.id.btn_window).setOnClickListener(this);
        v.findViewById(R.id.bt_touch_sensitivity).setOnClickListener(this);
        btn_mic=v.findViewById(R.id.btn_mic);
        btn_mic.setOnClickListener(this);
        v.findViewById(R.id.btn_display_1).setOnClickListener(this);
        v.findViewById(R.id.bt_virtual_view).setOnClickListener(this);
        v.findViewById(R.id.bt_display).setOnClickListener(this);
        v.findViewById(R.id.bt_device).setOnClickListener(this);
        v.findViewById(R.id.bt_audio_rumble).setOnClickListener(this);
        v.findViewById(R.id.bt_other_setting).setOnClickListener(this);
        v.findViewById(R.id.btn_soft_function).setOnClickListener(this);
        btn_virtual_mouse.setOnClickListener(this);
        btn_monitor_wechsel.setOnClickListener(this);

        v.findViewById(R.id.btn_performance).setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                if(game!=null){
                    game.switchHUD();
                }
                return false;
            }
        });
        refreshMicButton();
//        v.findViewById(R.id.btn_soft_keyboard).setOnLongClickListener(new View.OnLongClickListener() {
//            @Override
//            public boolean onLongClick(View v) {
//                if(game!=null){
//                    game.sendClipboardText();
//                }
//                return false;
//            }
//        });

        tx_title_battery=v.findViewById(R.id.tx_title_battery);
        tx_title_battery.setText(getPhoneBattery(getActivity())+"%");
    }

    @Override
    public float getDimAmount() {
        return super.getDimAmount();
    }

    @Override
    public void onClick(View v) {
        if (v.getId() == R.id.btn_virtual_mouse) {
            if (game != null) {
                game.toggleVirtualMouse();
            }
            dismiss();
            return;
        }

        if (v.getId() == R.id.btn_monitor_wechsel) {
            monitorWechseln();
            return;
        }

        if (v.getId() == R.id.btn_display_1) {
            if (game != null && game.isHostDisplayApiUnavailable()) {
                showLegacyDisplayControls();
                return;
            }
            GameHostDisplaysFragment fragment = new GameHostDisplaysFragment();
            fragment.setTargetFragment(this, 0);
            fragment.setWidth(UiHelper.dpToPx(getActivity(), 364));
            fragment.show(getFragmentManager());
            return;
        }

        //操作
        if(v.getId()==R.id.btn_soft_function){
            GameFunctionFragment fragment=new GameFunctionFragment();
            fragment.setWidth(UiHelper.dpToPx(getActivity(),364));
            fragment.setTitle("Aktion");
            fragment.setOnClick(new GameFunctionFragment.onClick() {
                @Override
                public void click(String title, int index) {
                    if(conn==null){
                        return;
                    }
                    switch (index){
                        case 0://注销
                            energie(EnergieBefehl.Art.ABMELDEN, title);
                            break;
                        case 1://关机
                            energie(EnergieBefehl.Art.HERUNTERFAHREN, title);
                            break;
                        case 2://睡眠
                            energie(EnergieBefehl.Art.ENERGIE_SPAREN, title);
                            break;
                        case 3://重启
                            energie(EnergieBefehl.Art.NEUSTART, title);
                            break;
                        case 4://任务管理器
                            sendKeys(new short[]{KeyboardTranslator.VK_LCONTROL, KeyboardTranslator.VK_LSHIFT, KeyboardTranslator.VK_ESCAPE});
                            break;
                        case 5://发送剪切板
                            if(game!=null){
                                game.sendClipboardText();
                            }
                            break;
                        case 6://打开剪切板
                            sendKeys(new short[]{KeyboardTranslator.VK_LWIN, KeyboardTranslator.VK_V});
                            break;
                        case 7://系统设置
                            sendKeys(new short[]{KeyboardTranslator.VK_LWIN, KeyboardTranslator.VK_I});
                            break;
                        case 8://我的电脑
                            sendKeys(new short[]{KeyboardTranslator.VK_LWIN, KeyboardTranslator.VK_E});
                            break;
                        case 9://移动中心
                            sendKeys(new short[]{KeyboardTranslator.VK_LWIN, KeyboardTranslator.VK_X});
                            break;
                        case 10://Win+P
                            sendKeys(new short[]{KeyboardTranslator.VK_LWIN, KeyboardTranslator.VK_P});
                            break;
                        case 11://显示器1
                            sendKeys(new short[]{KeyboardTranslator.VK_LCONTROL,KeyboardTranslator.VK_LMENU, KeyboardTranslator.VK_LSHIFT, KeyboardTranslator.VK_F1});
                            break;
                        case 12://显示器2
                            sendKeys(new short[]{KeyboardTranslator.VK_LCONTROL,KeyboardTranslator.VK_LMENU, KeyboardTranslator.VK_LSHIFT, KeyboardTranslator.VK_F2});
                            break;
                        case 13://显示器3
                            sendKeys(new short[]{KeyboardTranslator.VK_LCONTROL,KeyboardTranslator.VK_LMENU, KeyboardTranslator.VK_LSHIFT, KeyboardTranslator.VK_F3});
                            break;
                        case 14://显示器4
                            sendKeys(new short[]{KeyboardTranslator.VK_LCONTROL,KeyboardTranslator.VK_LMENU, KeyboardTranslator.VK_LSHIFT, KeyboardTranslator.VK_F4});
                            break;
                        case 15://HDR开关
                            sendKeys(new short[]{KeyboardTranslator.VK_LWIN, KeyboardTranslator.VK_LMENU, KeyboardTranslator.VK_B});
                            break;
                    }
                }
            });
            fragment.show(getFragmentManager());
            return;
        }

        //断开链接
        if(v.getId()==R.id.btn_unlink){
            dismiss();
            if(game!=null){
                game.finish();
            }
            return;
        }
        if(v.getId()==R.id.btn_exit){
            dismiss();
            if(game!=null){
                game.isQuitSteamingFlag=true;
                game.disconnect();
            }
            return;
        }

        if(v.getId()==R.id.btn_swicth_screen){
            dismiss();
            if(game!=null){
                game.switchLandscapePortraitScreen();
            }
            return;
        }
        if(v.getId()==R.id.btn_game_pad){
            if(game!=null){
                game.showHideVirtualController();
                btn_game_pad.setBackgroundResource(game.prefConfig.onscreenController?R.drawable.ic_game_menu_btn_green_selector:R.drawable.ic_game_menu_btn_selector);
            }
            return;
        }

        if(v.getId()==R.id.btn_performance){
            if(game!=null){
                game.showHUD();
                btn_performance.setBackgroundResource(game.prefConfig.enablePerfOverlay?R.drawable.ic_game_menu_btn_green_selector:R.drawable.ic_game_menu_btn_selector);
            }
            return;
        }

        if(v.getId()==R.id.btn_v_keyboard){
            if(game!=null){
                game.showHideKeyboardController();
                btn_v_keyboard.setBackgroundResource(game.prefConfig.enableKeyboard?R.drawable.ic_game_menu_btn_green_selector:R.drawable.ic_game_menu_btn_selector);
            }
            return;
        }

        if(v.getId()==R.id.btn_keyboard){
            if(game!=null){
                game.showHidekeyBoardLayoutController();
            }
            return;
        }

        if(v.getId()==R.id.btn_soft_keyboard){
            dismiss();
            if(game!=null){
                toggleKeyboard();
            }
            return;
        }

        if(v.getId()==R.id.btn_screen_move){
            dismiss();
            if(game!=null){
                game.screenMoveZoom();
            }
            return;
        }

        if(v.getId()==R.id.btn_desktop){
            if(conn!=null){
                sendKeys(new short[]{KeyboardTranslator.VK_LWIN, KeyboardTranslator.VK_D});
            }
            return;
        }

        if(v.getId()==R.id.btn_window){
            if(conn!=null){
                sendKeys(new short[]{KeyboardTranslator.VK_LWIN, KeyboardTranslator.VK_TAB});
            }
            return;
        }

        if(v.getId()==R.id.btn_mic){
//            if(conn!=null){
//                sendKeys(new short[]{KeyboardTranslator.VK_LCONTROL,KeyboardTranslator.VK_LMENU, KeyboardTranslator.VK_LSHIFT, KeyboardTranslator.VK_F12});
//            }
            if(game!=null){
                game.switchMic();
                refreshMicButton();
                btn_mic.postDelayed(this::refreshMicButton, 400);
                btn_mic.postDelayed(this::refreshMicButton, 1200);
            }
            return;
        }

        if(v.getId()==R.id.btn_gamepad_mouse){
            if (game != null) {
                game.toggleGamepadMouseMode();
                refreshGamepadMouseButton();
            }
            return;
        }


        if(v.getId()==R.id.bt_quick_list){
            GameListQuickFragment fragment=new GameListQuickFragment();
            fragment.setWidth(UiHelper.dpToPx(getActivity(),364));
            fragment.setTitle("Tastenkürzel (kursive Einträge lange drücken zum Löschen)");
            if(game!=null){
                fragment.setEnableClearDefaultSpecial(game.prefConfig.enableClearDefaultSpecial);
            }
            fragment.setOnClick(new GameListQuickFragment.onClick() {
                @Override
                public void click(GameMenuQuickBean bean) {
                    if(bean==null){
                        return;
                    }
                    if(!TextUtils.isEmpty(bean.getName())){
                        Toast.makeText(getActivity(),bean.getName(),Toast.LENGTH_SHORT).show();
                    }
                    //原来的快捷键列表逻辑
                    if(TextUtils.isEmpty(bean.getId())){
                        if(conn!=null){
                            sendKeys(bean.getDatas());
                        }
                        return;
                    }
                    sendQuickKeylist(bean.getCodes());

                }
            });
            fragment.show(getFragmentManager());
            return;
        }
        if(v.getId()==R.id.bt_touch_list){
            // EXTENSION DEVELOPMENT [EXT-TOUCHPAD-MULTI-GESTURE] [MODIFIED] BEGIN
            // Keep actions appended after the mouse modes stable when extensions add modes.
            final int mouseModeCount = getResources()
                    .getStringArray(R.array.mouse_model_names_axi).length;
            // EXTENSION DEVELOPMENT [EXT-TOUCHPAD-MULTI-GESTURE] [MODIFIED] END
            GameListMouseFragment fragment=new GameListMouseFragment();
            fragment.setWidth(UiHelper.dpToPx(getActivity(),364));
            fragment.setTitle("Maus und Touch");
            fragment.setOnClick(new GameListMouseFragment.onClick() {
                @Override
                public void click(String title, int index) {
                    // EXTENSION DEVELOPMENT [EXT-TOUCHPAD-MULTI-GESTURE] [MODIFIED] BEGIN
                    if(!TextUtils.isEmpty(title)&&index!=mouseModeCount + 1){
                        Toast.makeText(getActivity(),title,Toast.LENGTH_SHORT).show();
                    }
                    if(game==null||index<0){
                        return;
                    }
                    if(index==mouseModeCount){
                        game.switchMouseLocalCursor();
                        return;
                    }
                    if(index==mouseModeCount + 1){
                        game.prefConfig.absoluteMouseMode=!game.prefConfig.absoluteMouseMode;
                        Toast.makeText(getActivity(),"Remote-Desktop-Mausmodus"+(game.prefConfig.absoluteMouseMode?"Aktiviert!":"Deaktiviert!"),Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if(index==mouseModeCount + 2){
                        if(conn!=null){
                            sendKeys(new short[]{KeyboardTranslator.VK_LCONTROL,KeyboardTranslator.VK_LMENU, KeyboardTranslator.VK_LSHIFT, KeyboardTranslator.VK_N});
                        }
                        return;
                    }
                    // EXTENSION DEVELOPMENT [EXT-TOUCHPAD-MULTI-GESTURE] [MODIFIED] END
                    game.switchMouseModel(index);
                }
            });
            fragment.show(getFragmentManager());
            return;
        }

        if(v.getId()==R.id.bt_touch_sensitivity){
            GameTouchFragment fragment=new GameTouchFragment();
            fragment.setWidth(UiHelper.dpToPx(getActivity(),364));
            fragment.setTitle("Touch-Empfindlichkeit");
            fragment.setPrefConfig(game==null?new PreferenceConfiguration():game.prefConfig);
            fragment.show(getFragmentManager());
            return;
        }

        if(v.getId()==R.id.bt_display){
            GameDisplayFragment fragment=new GameDisplayFragment();
            fragment.setWidth(UiHelper.dpToPx(getActivity(),364));
            fragment.setTitle("Anzeige");
            fragment.setOnClick(new GameDisplayFragment.onClick() {
                @Override
                public void click() {
                    dismiss();
                    if(game!=null){
                        game.finish();
                    }
                }
            });
            fragment.setPrefConfig(game==null?new PreferenceConfiguration():game.prefConfig);
            fragment.show(getFragmentManager());
            return;
        }

        if(v.getId()==R.id.bt_device){
            GameDisplayDeviceFragment fragment=new GameDisplayDeviceFragment();
            fragment.setWidth(UiHelper.dpToPx(getActivity(),364));
            fragment.setTitle("Peripherie");
            fragment.setOnClick((index, flag) -> {
                if(index==1){
                    game.setDualSenseTrigger();
                }
            });
            fragment.setPrefConfig(game==null?new PreferenceConfiguration():game.prefConfig);
            fragment.show(getFragmentManager());
            return;
        }

        if(v.getId() == R.id.bt_audio_rumble){
            GameAudioHapticsFragment fragment = new GameAudioHapticsFragment();
            fragment.setWidth(UiHelper.dpToPx(getActivity(),364));
            fragment.setTitle("Audio-Vibration");
            fragment.setOnSettingsChangedListener(() -> {
                if (game != null) {
                    game.setAudioHapticsSettings();
                }
            });
            fragment.setPrefConfig(game == null ? new PreferenceConfiguration() : game.prefConfig);
            fragment.show(getFragmentManager());
            return;
        }

        if(v.getId() == R.id.bt_other_setting){
            GameDisplaySettingFragment fragment=new GameDisplaySettingFragment();
            fragment.setWidth(UiHelper.dpToPx(getActivity(),364));
            fragment.setTitle("Sonstiges");
            fragment.setOnClick(new GameDisplaySettingFragment.onClick() {
                @Override
                public void click(int index,boolean flag) {
                    if(game==null){
                        return;
                    }
                    //悬浮球
                    if(index==0){
                        if(flag){
                            game.showFloatView();
                            return;
                        }
                        game.hideFloatView();
                        return;
                    }
                    //显示震动信息
                    if(index==1){
                        game.switchPerformanceRumbleHUD();
                        return;
                    }
                    //性能信息点击
                    if(index==2){
                        game.switchPerformanceLiteHudclick();
                        return;
                    }
                    //性能信息缩放
                    if(index==3){
                        game.setPerformanceOverlayZoom();
                        return;
                    }
                    //模拟体感
                    if(index==4){
                        game.setMotionForceGyro();
                        return;
                    }
                    //性能信息 边距
                    if(index==5){
                        game.setPerformanceOverlayLiteMagin();
                        return;
                    }
                    //完整/精简性能信息
                    if(index==6){
                        game.setPerformanceOverlayMode();
                        return;
                    }
                }
            });
            fragment.setPrefConfig(game==null?new PreferenceConfiguration():game.prefConfig);
            fragment.show(getFragmentManager());
            return;
        }

        if(v.getId()==R.id.bt_virtual_view){
            GameMenuVirtualViewFragment fragment=new GameMenuVirtualViewFragment();
            fragment.setWidth(UiHelper.dpToPx(getActivity(),364));
            fragment.setTitle("Virtueller Controller und virtuelle Tasten");
            fragment.setGamePadMode(game==null? KeyBoardController.ControllerMode.NONE:game.getVirtualControllerMode());
            fragment.setGameKeyMode(game==null? KeyBoardController.ControllerMode.NONE:game.getVirtualKeyControllerMode());
            fragment.setPrefConfig(game==null?new PreferenceConfiguration():game.prefConfig);
            fragment.setDsTouchpadState(game != null && game.isDsTouchpadSupported(),
                    game != null && game.isDsTouchpadVisible());
            fragment.setOnClick(new GameMenuVirtualViewFragment.onClick() {
                @Override
                public void click(String name, int index) {
                    if(game==null){
                        return;
                    }
                    game.updateVirtualView();
//                    Toast.makeText(getActivity(),"Erfolgreich aktualisiert!",Toast.LENGTH_SHORT).show();
                }

                @Override
                public void switchModeGamePad(String name, KeyBoardController.ControllerMode mode) {
                    if(game==null){
                        return;
                    }
                    game.switchVirtualController(mode);
                }

                @Override
                public void switchModeGameKey(String name, KeyBoardController.ControllerMode mode) {
                    if(game==null){
                        return;
                    }
                    game.switchVirtualKeyController(mode);
                }

                @Override
                public boolean toggleDsTouchpad() {
                    return game != null && game.toggleDsTouchpad();
                }
            });
            fragment.show(getFragmentManager());
            return;
        }

    }

    private void toggleKeyboard(){
        if (!game.hasWindowFocus()) {
            new Handler().postDelayed(() -> toggleKeyboard(),10);
            return;
        }
        game.toggleKeyboard();
    }

    public void setGame(Game game) {
        this.game = game;
    }

    public void setConn(NvConnection conn) {
        this.conn = conn;
    }

    @Override
    public void onDismiss(DialogInterface dialog) {
        super.onDismiss(dialog);
        if (game != null) {
            game.onGameMenuDismissed();
            game.setVirtualMouseInputSuppressed(false);
            game.setVideoZoomInputSuppressed(false);
        }
    }


    private static byte getModifier(short key) {
        switch (key) {
            case KeyboardTranslator.VK_LSHIFT:
                return KeyboardPacket.MODIFIER_SHIFT;
            case KeyboardTranslator.VK_LCONTROL:
                return KeyboardPacket.MODIFIER_CTRL;
            case KeyboardTranslator.VK_LWIN:
                return KeyboardPacket.MODIFIER_META;
            case KeyboardTranslator.VK_LMENU:
                return KeyboardPacket.MODIFIER_ALT;
            default:
                return 0;
        }
    }

    private void energie(EnergieBefehl.Art art, String titel) {
        if (game == null) {
            return;
        }
        EnergieBefehl.ausfuehren(game, conn,
                game.getIntent().getStringExtra(Game.EXTRA_PC_UUID),
                game.getIntent().getStringExtra(Game.EXTRA_HOST), art, titel);
    }

    /** Monitor 1 ⇄ 2 am PC umschalten. Sunshine startet am PC neu, daher Neuverbindung. */
    private void monitorWechseln() {
        if (game == null) {
            return;
        }
        final String uuid = game.getIntent().getStringExtra(Game.EXTRA_PC_UUID);
        final String host = game.getIntent().getStringExtra(Game.EXTRA_HOST);
        new Thread(() -> {
            HubDienst dienst = uuid != null ? new HubDienst(game, uuid, host) : null;
            if (dienst == null || !dienst.gekoppelt()) {
                game.runOnUiThread(() -> Toast.makeText(game,
                        game.getString(R.string.hub_monitor_fehler), Toast.LENGTH_SHORT).show());
                return;
            }
            String monitor;
            try {
                monitor = dienst.monitorWechseln();
            } catch (HubDienst.Fehler e) {
                game.runOnUiThread(() -> Toast.makeText(game,
                        game.getString(R.string.hub_monitor_fehler), Toast.LENGTH_SHORT).show());
                return;
            }
            final String name = monitor;
            game.runOnUiThread(() -> {
                Toast.makeText(game,
                        game.getString(R.string.hub_monitor_gewechselt, name),
                        Toast.LENGTH_SHORT).show();
                // Sunshine startet am PC neu, daher neu verbinden:
                // aktuelle Activity beenden und nach 6 s den Stream neu starten.
                final Intent neu = new Intent(game.getIntent());
                neu.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                game.finish();
                new Handler(Looper.getMainLooper()).postDelayed(() ->
                        game.getApplicationContext().startActivity(neu), 6000);
            });
        }).start();
    }

    public void sendKeys(short[] keys) {
        sendKeys(conn,keys);
    }

    public static void sendKeys(NvConnection conn, short[] keys) {
        final byte[] modifier = {(byte) 0};

        for (short key : keys) {
            conn.sendKeyboardInput(key, KeyboardPacket.KEY_DOWN, modifier[0], (byte) 0);

            // Apply the modifier of the pressed key, e.g. CTRL first issues a CTRL event (without
            // modifier) and then sends the following keys with the CTRL modifier applied
            modifier[0] |= getModifier(key);
        }

        new Handler().postDelayed((() -> {

            for (int pos = keys.length - 1; pos >= 0; pos--) {
                short key = keys[pos];

                // Remove the keys modifier before releasing the key
                modifier[0] &= ~getModifier(key);

                conn.sendKeyboardInput(key, KeyboardPacket.KEY_UP, modifier[0], (byte) 0);
            }
        }), KEY_UP_DELAY);
    }

    /** Reuse the original operations sheet and its existing shortcut handlers for older hosts. */
    void showLegacyDisplayControls() {
        View view = getView();
        if (view != null && isAdded()) {
            onClick(view.findViewById(R.id.btn_soft_function));
        }
    }

    private static final long KEY_UP_DELAY = 25;


    private int getPhoneBattery(Context context) {
        try{
            int level = 0;
            Intent batteryInfoIntent = context.getApplicationContext().registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            level = batteryInfoIntent.getIntExtra("level", 0);
            int batterySum = batteryInfoIntent.getIntExtra("scale", 100);
            return 100 * level / batterySum;
        }catch (Exception e){
            e.printStackTrace();
        }
        return 100;
    }

    private void sendQuickKeylist(String codes){
        if(TextUtils.isEmpty(codes)){
            return;
        }
        String[] keys=codes.split(",");
        for (int i = 0; i < keys.length; i++) {
            game.keyboardEvent(true, Short.parseShort(keys[i]));
        }
        new Handler().postDelayed((() -> {
            for (int i = keys.length - 1; i >= 0; i--) {
                game.keyboardEvent(false, Short.parseShort(keys[i]));
            }
        }), KEY_UP_DELAY);
    }
}
