-- ThorButtons: shows the Thor's buttons in Voices of the Void's key prompts.
--
-- Every prompt in the game ("Grab - Press {E}", "Pickup - Hold {R}", the tutorial hints ...) gets
-- the key's name from the engine's Key_GetDisplayName. This mod hooks that one native function
-- and answers with the controller button that the launcher maps to the key, so the prompt reads
-- "Grab - Press X" instead. Keys the controller doesn't reach keep their keyboard names, and
-- player rebinds still work because the game asks for the key it actually uses.
--
-- The launcher writes buttons.txt next to this folder's Scripts/ at every PLAY, one
-- "<UE key name>\t<label>" per line, from its controller layout. No file (controller or prompts
-- off) means this mod does nothing at all.
--
-- The keybinds menu uses the same function; there the real keyboard names are put back so the
-- player can still see and change their keyboard binds.

local function scriptDir()
    local src = debug.getinfo(1, "S").source or ""
    src = src:gsub("^@", "")
    return src:match("^(.*)[/\\][^/\\]+[/\\][^/\\]+$") or "."
end

local function log(msg) print("[ThorButtons] " .. msg .. "\n") end

local labels = {}
do
    local f = io.open(scriptDir() .. "\\buttons.txt", "r")
    if f then
        for line in f:lines() do
            local key, label = line:match("^([^\t#]+)\t([^\r\n]+)")
            if key and label then labels[key] = label end
        end
        f:close()
    end
end
if next(labels) == nil then
    log("no buttons.txt: prompts keep keyboard names")
    return
end

-- Keyboard names as the engine gave them, so the keybinds menu can show them again.
local original = {}
local labelText = {}
for key, label in pairs(labels) do labelText[key] = FText(label) end

-- UE4SS hands over the key and the return value as two params; tell them apart by content
-- rather than by position, which has differed between UE4SS builds.
local function split(a, b)
    local key, ret
    for _, p in ipairs({a, b}) do
        local ok, name = pcall(function() return p:get().KeyName:ToString() end)
        if ok and type(name) == "string" then key = name else ret = p end
    end
    return key, ret
end

local hooked, err = pcall(RegisterHook, "/Script/Engine.KismetInputLibrary:Key_GetDisplayName",
    function() end,
    function(_, a, b)
        local name, ret = split(a, b)
        local text = name and labelText[name]
        if not text then return nil end
        if original[name] == nil and ret then
            local ok, s = pcall(function() return ret:get():ToString() end)
            if ok then original[name] = s end
        end
        return text
    end)
if not hooked then
    log("couldn't hook Key_GetDisplayName: " .. tostring(err))
    return
end

-- ------------------------------------------------------------------ keybinds menu
local SLOT = "/Game/umg/components/uicomp_keybindSlot.uicomp_keybindSlot_C"
local KEY_FIELD = "key_5_7DFFFB4645768511021CD2B3B6C2997F"

local function restore(slot)
    pcall(function()
        if not slot:IsValid() then return end
        local name = slot.data[KEY_FIELD].KeyName:ToString()
        local kb = original[name]
        if kb then slot.text_key:SetText(FText(kb)) end
    end)
end

local slotHooks = false
NotifyOnNewObject(SLOT, function()
    if slotHooks then return end
    slotHooks = true
    -- Registered on the game thread once the class exists. Construct runs when the menu opens,
    -- setBind after the player picks a new key: both write text_key from Key_GetDisplayName.
    ExecuteInGameThread(function()
        for _, fn in ipairs({"Construct", "setBind"}) do
            local ok, e = pcall(RegisterHook, SLOT .. ":" .. fn, function(ctx) restore(ctx:get()) end)
            if not ok then log("keybinds menu hook " .. fn .. " failed: " .. tostring(e)) end
        end
        -- Slots built before the hooks existed (the menu is made once at the title screen).
        local slots = FindAllOf("uicomp_keybindSlot_C")
        if slots then for _, slot in ipairs(slots) do restore(slot) end end
    end)
end)

local n = 0
for _ in pairs(labels) do n = n + 1 end
log("prompts show controller buttons for " .. n .. " keys")
