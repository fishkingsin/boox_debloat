--[[--
2-boox-lockscreen.lua tells BOOX Lock Dashboard (com.example.booxlockscreen) when reading
progress changes, by sending an explicit broadcast to its RefreshReceiver.

  ReaderUI.onFlushSettings  unless a send happened less than 60 s ago. Closing a book, suspending,
                            and the flush gesture all call it.
  ReaderFooter page turns   only after 300 s and a 0.05 progress change
--]]

local android = require("android")
local ffi = require("ffi")
local logger = require("logger")
local ReaderFooter = require("apps/reader/modules/readerfooter")
local ReaderUI = require("apps/reader/readerui")

local PKG = "com.example.booxlockscreen"
local CLS = PKG .. ".refresh.RefreshReceiver"
local ACTION = PKG .. ".action.REFRESH"
local FLAG_INCLUDE_STOPPED_PACKAGES = 0x20
local FLUSH_GAP_S = 60
local TURN_GAP_S = 300
local TURN_DELTA = 0.05

local last_sent_at = 0
local last_percent = nil

local function has_java_exception(env)
    return env[0].ExceptionCheck(env) ~= 0
end

local function send_broadcast()
    android.jni:context(android.app.activity.vm, function(jni)
        local env = jni.env
        local intent_class = env[0].FindClass(env, "android/content/Intent")
        local action = env[0].NewStringUTF(env, ACTION)
        local pkg = env[0].NewStringUTF(env, PKG)
        local cls = env[0].NewStringUTF(env, CLS)
        local ctor = env[0].GetMethodID(env, intent_class, "<init>", "(Ljava/lang/String;)V")
        if ctor == nil then
            env[0].ExceptionClear(env)
            env[0].DeleteLocalRef(env, cls)
            env[0].DeleteLocalRef(env, pkg)
            env[0].DeleteLocalRef(env, action)
            env[0].DeleteLocalRef(env, intent_class)
            error("Intent(String) constructor not found")
        end
        local intent = env[0].NewObject(env, intent_class, ctor, action)
        local with_class = jni:callObjectMethod(intent, "setClassName",
            "(Ljava/lang/String;Ljava/lang/String;)Landroid/content/Intent;", pkg, cls)
        local with_flags = jni:callObjectMethod(intent, "addFlags",
            "(I)Landroid/content/Intent;", ffi.new("int32_t", FLAG_INCLUDE_STOPPED_PACKAGES))
        jni:callVoidMethod(android.app.activity.clazz, "sendBroadcast",
            "(Landroid/content/Intent;)V", intent)
        if has_java_exception(env) then
            env[0].ExceptionClear(env)
            logger.warn("boox-lockscreen: sendBroadcast raised a Java exception")
        end
        if with_flags ~= nil then
            env[0].DeleteLocalRef(env, with_flags)
        end
        if with_class ~= nil then
            env[0].DeleteLocalRef(env, with_class)
        end
        env[0].DeleteLocalRef(env, intent)
        env[0].DeleteLocalRef(env, cls)
        env[0].DeleteLocalRef(env, pkg)
        env[0].DeleteLocalRef(env, action)
        env[0].DeleteLocalRef(env, intent_class)
    end)
end

local function progress_of(widget)
    if widget.percent_finished ~= nil then
        return widget.percent_finished
    end
    local footer = widget.footer or (widget.view and widget.view.footer)
    return footer and footer.percent_finished or nil
end

local function notify(widget)
    local ok, err = pcall(send_broadcast)
    last_sent_at = os.time()
    last_percent = progress_of(widget)
    if ok then
        logger.info("boox-lockscreen: sent refresh broadcast, percent", last_percent)
    else
        logger.err("boox-lockscreen: broadcast failed:", err)
    end
end

local function wrap(class, method_name, should_send)
    local original = class[method_name]
    class[method_name] = function(self, ...)
        local a, b, c = original(self, ...)
        if should_send(self) then
            notify(self)
        end
        return a, b, c
    end
end

wrap(ReaderUI, "onFlushSettings", function()
    return os.time() - last_sent_at >= FLUSH_GAP_S
end)

for _, name in ipairs({ "onPageUpdate", "onPosUpdate" }) do
    wrap(ReaderFooter, name, function(footer)
        if os.time() - last_sent_at < TURN_GAP_S then
            return false
        end
        local percent = footer.percent_finished
        if percent == nil then
            return false
        end
        if last_percent == nil then
            last_percent = percent
            return false
        end
        return math.abs(percent - last_percent) >= TURN_DELTA
    end)
end

logger.info("boox-lockscreen: patch loaded")
