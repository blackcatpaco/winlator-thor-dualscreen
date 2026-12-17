-- ThorLink: connects Voices of the Void to the bottom-screen panel of the Thor launcher.
--
-- The panel app and this mod talk through two small text files in ThorLink/link/:
--   state.json  written here about five times a second (live game state for the panel)
--   cmd.txt     written by the app; one command per line: "<seq>\t<verb>\t<arg>\t<arg>..."
-- Commands run on the game thread. Every result is echoed back in state.json ("ack" and "log").
--
-- Names below come from the game's own blueprints (a0.10 build): mainGamemode_C holds the
-- computer desk as analogPanels (analogDScreenTest_C), the clock as daynightCycle, the dishes
-- as dishs, the save as save_slot. Everything is read defensively: a missing name only blanks
-- that one field, so a game update degrades the panel instead of crashing the game.

local VERSION = 2
local TICK_MS = 200

local function scriptDir()
    local src = debug.getinfo(1, "S").source or ""
    src = src:gsub("^@", "")
    return src:match("^(.*)[/\\][^/\\]+[/\\][^/\\]+$") or "."
end

-- The app creates this folder before it starts the game.
local LINK = scriptDir() .. "\\link\\"

-- ------------------------------------------------------------------ helpers

local function try(f, ...)
    local ok, v = pcall(f, ...)
    if ok then return v end
    return nil
end

local function valid(o)
    local t = type(o)
    return (t == "userdata" or t == "table") and try(function() return o:IsValid() end) == true
end

--- Reads obj[name] and turns it into a plain Lua value where possible.
local function plain(v)
    local t = type(v)
    if t == "number" or t == "boolean" or t == "string" or v == nil then return v end
    if t == "userdata" or t == "table" then
        local s = try(function() return v:ToString() end)
        if type(s) == "string" then return s end
        if valid(v) then return try(function() return v:GetFName():ToString() end) end
    end
    return nil
end

local function get(obj, name)
    if not valid(obj) then return nil end
    return try(function() return obj[name] end)
end

local function num(obj, name)
    local v = get(obj, name)
    if type(v) == "number" then return v end
    return nil
end

local function bool(obj, name)
    local v = get(obj, name)
    if type(v) == "boolean" then return v end
    return nil
end

local function str(obj, name)
    local v = get(obj, name)
    if v == nil then return nil end
    return plain(v)
end

-- ------------------------------------------------------------------ JSON (output only)

local function esc(s)
    return (s:gsub('[%c"\\]', function(c)
        if c == '"' then return '\\"' end
        if c == "\\" then return "\\\\" end
        if c == "\n" then return "\\n" end
        if c == "\r" then return "" end
        if c == "\t" then return "\\t" end
        return string.format("\\u%04x", c:byte())
    end))
end

local function json(v)
    local t = type(v)
    if v == nil then return "null" end
    if t == "boolean" then return v and "true" or "false" end
    if t == "number" then
        if v ~= v or v == math.huge or v == -math.huge then return "null" end
        if math.type and math.type(v) == "integer" then return tostring(v) end
        local s = string.format("%.4f", v):gsub("0+$", ""):gsub("%.$", "")
        return s
    end
    if t == "string" then return '"' .. esc(v) .. '"' end
    if t == "table" then
        local mt = getmetatable(v)
        if #v > 0 or (mt and mt.array) then
            local parts = {}
            for i = 1, #v do parts[i] = json(v[i]) end
            return "[" .. table.concat(parts, ",") .. "]"
        end
        local parts = {}
        for k, x in pairs(v) do
            if x ~= nil then parts[#parts + 1] = '"' .. esc(tostring(k)) .. '":' .. json(x) end
        end
        return "{" .. table.concat(parts, ",") .. "}"
    end
    return "null"
end

local function writeAtomic(name, text)
    local tmp = LINK .. name .. ".tmp"
    local f = io.open(tmp, "w")
    if not f then return false end
    f:write(text)
    f:close()
    os.remove(LINK .. name)
    return os.rename(tmp, LINK .. name)
end

-- ------------------------------------------------------------------ game objects

local cache = {}

local function gamemode()
    if not valid(cache.gm) then cache.gm = try(FindFirstOf, "mainGamemode_C") end
    if valid(cache.gm) then return cache.gm end
    return nil
end

--- Named roots that commands and the inspector can address.
local function root(name)
    local gm = gamemode()
    if name == "gm" then return gm end
    if not gm then return nil end
    if name == "panels" then return get(gm, "analogPanels") end
    if name == "clock" then return get(gm, "daynightCycle") end
    if name == "save" then return get(gm, "save_slot") end
    if name == "power" then return get(gm, "powerControl") end
    if name == "car" then return get(gm, "car") end
    if name == "player" then
        local p = get(gm, "mainPlayer")
        if valid(p) then return p end
        if not valid(cache.player) then cache.player = try(FindFirstOf, "mainPlayer_C") end
        return cache.player
    end
    return nil
end

-- ------------------------------------------------------------------ state

local ARRAY = { array = true }
local log = setmetatable({}, ARRAY)
local ack = 0
local tick = 0
local dishCache, dishTick = nil, -100
local watch = {}

local function addLog(s)
    log[#log + 1] = s
    while #log > 8 do table.remove(log, 1) end
end

local function readClock(clock)
    if not valid(clock) then return nil end
    local h, m, d = {}, {}, {}
    local ok = pcall(function() clock:getNamedDaytime(h, m, d) end)
    local out = { day = num(clock, "day"), rain = bool(clock, "isRaining"), fog = num(clock, "thickFog"),
                  weekDay = num(clock, "weekDay"), phase = num(clock, "phase") }
    if ok then out.hour = h.Hour; out.minute = m.Minute; out.dayNum = d.Day end
    return out
end

local function vec(v)
    if v == nil then return nil end
    return { x = try(function() return v.X end), y = try(function() return v.Y end), z = try(function() return v.Z end) }
end

local function readDishes(gm)
    local arr = get(gm, "dishs")
    if arr == nil then return nil end
    local out = setmetatable({}, ARRAY)
    pcall(function()
        arr:ForEach(function(_, elem)
            local d = elem:get()
            if valid(d) then
                local loc = try(function() return d:K2_GetActorLocation() end)
                out[#out + 1] = {
                    i = num(d, "index"), cal = num(d, "calibration"), name = str(d, "nameDish"),
                    x = loc and try(function() return loc.X end), y = loc and try(function() return loc.Y end),
                }
            end
        end)
    end)
    return out
end

-- ------------------------------------------------------------------ player vitals (PLAYER tab)
-- The HUD reads these straight off mainPlayer: save_health/save_maxHealth/save_food/save_sleep are
-- the live values (the "save_" prefix only means they go into the save). Sanity lives on the
-- gamemode's light-sanity ticker, status effects are effect_C actors in gm.Effects
-- (effectName = list_effects row: foodPoison, nausea, sleepy, lsd, poo, bloodLoss, vaccine, vaccine_a).

local function round(v, d)
    if type(v) ~= "number" then return nil end
    local m = 10 ^ (d or 0)
    return math.floor(v * m + 0.5) / m
end

local vitalsCache, vitalsTick = nil, -100

local function readVitals(gm, p)
    if not valid(p) then return nil end
    local v = {
        health = round(num(p, "save_health")), maxHealth = round(num(p, "save_maxHealth")),
        food = round(num(p, "save_food")), sleep = round(num(p, "save_sleep")),
        coffee = round(num(p, "save_coffeePower")), pills = round(num(p, "save_gasolinepilled")),
        radiation = round(num(p, "irradiation"), 1), air = round(num(p, "air")),
        burning = bool(p, "isBurning"), exhausted = bool(p, "isExhausted_bool"),
        underwater = bool(p, "underwaterPlayer"), inWater = bool(p, "inWater"),
        ragdoll = bool(p, "isRagdoll"), dead = bool(p, "dead"),
        geiger = bool(p, "equipped_geiger"), sanityOn = bool(p, "save_enableSanity"),
    }
    local ins = get(gm, "obj_tickerInsanity")
    if valid(ins) then
        v.sanity = round(num(ins, "sanity"), 2); v.sanityTier = num(ins, "eventTier")
        v.sanityDrain = round(num(ins, "drain"), 2); v.light = round(num(ins, "lightLevel"), 2)
    end
    local fx = setmetatable({}, ARRAY)
    pcall(function()
        get(gm, "Effects"):ForEach(function(_, elem)
            local e = elem:get()
            if valid(e) and bool(e, "terminated") ~= true then
                fx[#fx + 1] = { name = str(e, "effectName"), time = round(num(e, "time")),
                                max = round(num(e, "maxTime")), strength = round(num(e, "strength"), 2) }
            end
        end)
    end)
    v.effects = fx
    return v
end

-- ------------------------------------------------------------------ PortaSTOLAS: desk consoles
-- The computer desk (analogDScreenTest_C) holds four consoles. Each is found by a few of its own
-- components (names from the a0.10 blueprint). The panel app shows the matching controls on the
-- bottom screen when the player stands at one, and drives them through the commands below.

local function desk()
    local gm = gamemode()
    local d = gm and get(gm, "analogPanels")
    if valid(d) then cache.desk = d; return d end
    if not valid(cache.desk) then cache.desk = try(FindFirstOf, "analogDScreenTest_C") end
    if valid(cache.desk) then return cache.desk end
    return nil
end

local CONSOLES = {
    coords = { "button_coords", "screen_coords" },
    download = { "button_downl_FF_spdAdd_15", "button_downl_PF_spdAdd_1", "button_downl_pdir_toggle", "screen_download" },
    playback = { "button_play_vol", "button_play_scroll", "button_play_right", "screen_play" },
    processing = { "button_comp_start", "button_comp_maxLevel", "button_comp_upload", "screen_comp" },
}
-- The knobs, by panel name: frequency x1 / x10 / x100 and polarity x1 / x5 / x15.
local KNOBS = {
    FF1 = "button_downl_FF_spdAdd_1", FF10 = "button_downl_FF_spdAdd_5", FF100 = "button_downl_FF_spdAdd_15",
    PF1 = "button_downl_PF_spdAdd_1", PF5 = "button_downl_PF_spdAdd_5", PF15 = "button_downl_PF_spdAdd_15",
}
local REACH = 330          -- cm from the eyes to a console's middle
local CONE = 0.70          -- cos of the widest view angle that still counts as facing it

local function loc3(c)
    local l = try(function() return c:K2_GetComponentLocation() end)
    if l == nil then return nil end
    local x, y, z = try(function() return l.X end), try(function() return l.Y end), try(function() return l.Z end)
    if type(x) ~= "number" then return nil end
    return x, y, z
end

local anchors, anchorTick = nil, -100
local function consoleAnchors(d)
    -- the desk does not move often; refresh every few seconds
    if anchors and tick - anchorTick < 15 then return anchors end
    anchors = {}
    for name, comps in pairs(CONSOLES) do
        local sx, sy, sz, n = 0, 0, 0, 0
        for _, cn in ipairs(comps) do
            local x, y, z = loc3(get(d, cn))
            if x then sx, sy, sz, n = sx + x, sy + y, sz + z, n + 1 end
        end
        if n > 0 then anchors[name] = { sx / n, sy / n, sz / n } end
    end
    anchorTick = tick
    return anchors
end

local function controller(p)
    local pc = try(function() return p:GetController() end)
    if valid(pc) then return pc end
    pc = try(FindFirstOf, "PlayerController")
    if valid(pc) then return pc end
    return nil
end

--- Eye position and view direction of the player: the player's own camera first, then the
--- camera manager, then the body.
local function view(p)
    local pc = controller(p)
    local x, y, z, pitch, yaw
    local camc = get(p, "Camera")
    if valid(camc) then
        local l = try(function() return camc:K2_GetComponentLocation() end)
        local r = try(function() return camc:K2_GetComponentRotation() end)
        if l and r then
            x, y, z = try(function() return l.X end), try(function() return l.Y end), try(function() return l.Z end)
            pitch, yaw = try(function() return r.Pitch end), try(function() return r.Yaw end)
        end
    end
    local cam = pc and get(pc, "PlayerCameraManager")
    if (type(x) ~= "number" or type(yaw) ~= "number") and valid(cam) then
        local l = try(function() return cam:GetCameraLocation() end)
        local r = try(function() return cam:GetCameraRotation() end)
        if l and r then
            x, y, z = try(function() return l.X end), try(function() return l.Y end), try(function() return l.Z end)
            pitch, yaw = try(function() return r.Pitch end), try(function() return r.Yaw end)
        end
    end
    if type(x) ~= "number" or type(yaw) ~= "number" then
        local l = try(function() return p:K2_GetActorLocation() end)
        local r = pc and try(function() return pc:GetControlRotation() end) or try(function() return p:K2_GetActorRotation() end)
        if not l or not r then return nil end
        x, y, z = l.X, l.Y, l.Z + 60
        pitch, yaw = r.Pitch or 0, r.Yaw or 0
    end
    local cp, sp = math.cos(math.rad(pitch)), math.sin(math.rad(pitch))
    return x, y, z, cp * math.cos(math.rad(yaw)), cp * math.sin(math.rad(yaw)), sp, pc
end

local current, lostTicks = nil, 0
local function readConsole(d, p)
    local x, y, z, fx, fy, fz = view(p)
    if not x then return nil end
    -- The desk's "seated at coordinates" flags (controllingCoordinatePanel, player_using) can stay
    -- set after the player stands up from a manual sit, so they never decide the console alone:
    -- detection always goes by where the player looks, and the flags only favour coords while the
    -- player is actually facing it.
    local flagged = bool(d, "controllingCoordinatePanel") == true or valid(get(d, "player_using"))
    local best, bestScore, bestDist = nil, -1, nil
    local scores = {}
    local near, nearDist, nearFacing = nil, math.huge, nil
    for name, a in pairs(consoleAnchors(d)) do
        local dx, dy, dz = a[1] - x, a[2] - y, a[3] - z
        local dist = math.sqrt(dx * dx + dy * dy + dz * dz)
        if dist < nearDist then
            near, nearDist = name, dist
            nearFacing = dist > 1 and (dx * fx + dy * fy + dz * fz) / dist or nil
        end
        if dist > 1 and dist < REACH then
            local facing = (dx * fx + dy * fy + dz * fz) / dist
            if facing > CONE then
                -- facing it matters most; being close breaks ties
                local score = facing - dist / (REACH * 4)
                scores[name] = score
                if score > bestScore then best, bestScore, bestDist = name, score, dist end
            end
        end
    end
    local seated = false
    if flagged and scores.coords then
        local ca = consoleAnchors(d).coords
        local dx, dy, dz = ca[1] - x, ca[2] - y, ca[3] - z
        seated = dx * dx + dy * dy + dz * dz < (REACH * 0.6) ^ 2
        if seated then best, bestScore, bestDist = "coords", scores.coords, math.sqrt(dx * dx + dy * dy + dz * dz) end
    end
    -- hysteresis: keep the current console unless another is clearly better or it is gone a while
    if current and scores[current] and best ~= current and bestScore - scores[current] < 0.06 then
        best, bestDist = current, nil
    end
    if best then current, lostTicks = best, 0
    elseif current then
        lostTicks = lostTicks + 1
        if lostTicks > 3 then current = nil end
    end
    -- near/facing tell the panel (and a crash report) how close the player is to the nearest console
    local out = { at = current, seated = (seated and current == "coords") or nil, dist = bestDist and math.floor(bestDist) or nil, near = near,
                  nearDist = near and math.floor(nearDist) or nil,
                  facing = nearFacing and math.floor(nearFacing * 100) / 100 or nil }
    return out
end

-- Auto-aim: turns the view onto one desk button so the panel's E or wheel lands on it, then back.
local aimSaved = nil
local function aimAt(name)
    if type(name) ~= "string" or not (name:match("^button_") or name:match("^screenbutton_")) then
        return "not a desk button: " .. tostring(name)
    end
    local d, p = desk(), root("player")
    if not d or not valid(p) then return "no desk or player" end
    local comp = get(d, name)
    local tx, ty, tz = loc3(comp)
    if not tx then return "no component " .. name end
    local x, y, z, _, _, _, pc = view(p)
    if not x or not pc then return "no view" end
    local dx, dy, dz = tx - x, ty - y, tz - z
    local dist = math.sqrt(dx * dx + dy * dy + dz * dz)
    if dist > REACH + 80 then return "too far from " .. name end
    if not aimSaved then aimSaved = try(function() local r = pc:GetControlRotation(); return { Pitch = r.Pitch, Yaw = r.Yaw, Roll = r.Roll } end) end
    local rot = { Pitch = math.deg(math.atan(dz, math.sqrt(dx * dx + dy * dy))), Yaw = math.deg(math.atan(dy, dx)), Roll = 0 }
    local ok, err = pcall(function() pc:SetControlRotation(rot) end)
    if not ok then return "aim failed: " .. tostring(err) end
    return "aimed " .. name
end

local function unaim()
    if not aimSaved then return "not aimed" end
    local pc = controller(root("player"))
    local saved = aimSaved
    aimSaved = nil
    if pc then pcall(function() pc:SetControlRotation(saved) end) end
    return "view restored"
end

--- One click of a Download knob, straight into the desk's own filter code (no aiming needed).
local function knob(which, delta)
    local d = desk()
    local cn = KNOBS[which]
    if not d or not cn then return "no knob " .. tostring(which) end
    local comp = get(d, cn)
    if not valid(comp) then return "no component " .. cn end
    local prev = get(d, "component_button")
    local ok, err = pcall(function()
        d.component_button = comp
        d:addFilterParam(tonumber(delta) or 0)
    end)
    pcall(function() d.component_button = prev end)
    if not ok then return "knob failed: " .. tostring(err) end
    return which .. " " .. tostring(delta)
end

local function readState()
    local gm = gamemode()
    local s = { mod = VERSION, tick = tick, ack = ack, log = log, game = gm ~= nil }
    if not gm then return s end

    local panels = desk()
    s.download = {
        active = bool(panels, "active_download"), progress = num(panels, "DL_downloading"),
        fr = num(panels, "DL_frData"), po = num(panels, "DL_poData"),
        frOffset = num(panels, "DL_FrFilterOffset"), poOffset = num(panels, "DL_poFilterOffset"),
        frFilter = bool(panels, "DL_activeFrFilter"), poFilter = bool(panels, "DL_activePoFilter"),
        polarityDir = num(panels, "DL_PolarityDir"), detect = num(panels, "DL_resDetecPercent"),
        speed = num(panels, "DL_downloadSpeed"),
        frSpeed = num(panels, "DL_FrFilterSpeed"), poSpeed = num(panels, "DL_poFilterSpeed"),
    }
    s.process = {
        active = bool(panels, "active_comp"), progress = num(panels, "comp_progress"),
        decoding = bool(panels, "comp_isDecodeActive"), level = num(panels, "comp_maxLevel"),
        downloading = num(panels, "comp_downloading"),
    }
    s.playback = {
        active = bool(panels, "active_play"), volume = num(panels, "play_volume"),
        index = num(panels, "play_selectIndex"), alpha = num(panels, "play_alpha"),
        text = (function() local t = str(panels, "play_signalText"); return t and t:sub(1, 160) or nil end)(),
    }
    s.coords = {
        active = bool(panels, "active_coords"), ping = bool(panels, "coord_isPing"),
        cooldown = num(panels, "coord_cooldown"), maxCooldown = num(panels, "coord_maxCooldown"),
        log = str(panels, "coord_coordLogText"), log2 = str(panels, "coord_coordLog2Text"),
        controlling = bool(panels, "controllingCoordinatePanel"),
    }
    s.radar = { angle = num(panels, "radar_angle"), alarm = bool(panels, "radar_hasAlarm"),
                using = valid(get(panels, "player_using")) }
    s.power = { total = num(gm, "totalPower"), used = num(gm, "usedPower"), ratio = num(gm, "powerRatio"),
                brokenServers = num(gm, "brokenServers") }
    s.save = { points = num(root("save"), "points") }
    s.clock = readClock(get(gm, "daynightCycle"))

    local p = root("player")
    if valid(panels) and valid(p) then
        local ok, c = pcall(readConsole, panels, p)
        s.console = ok and c or { error = tostring(c) }
    end
    if valid(p) then
        local loc = try(function() return p:K2_GetActorLocation() end)
        local rot = try(function() return p:K2_GetActorRotation() end)
        s.player = vec(loc) or {}
        s.player.yaw = rot and try(function() return rot.Yaw end)
        s.player.dead = bool(p, "dead")
    end

    -- Vitals change slowly: once a second is plenty and keeps state.json from rewriting every tick.
    if tick - vitalsTick >= 5 or vitalsCache == nil then
        vitalsCache = readVitals(gm, p)
        vitalsTick = tick
    end
    s.vitals = vitalsCache

    if tick - dishTick >= 10 or dishCache == nil then
        dishCache = readDishes(gm)
        dishTick = tick
    end
    s.dishes = dishCache

    if next(watch) then
        local w = {}
        for key, spec in pairs(watch) do w[key] = plain(get(root(spec[1]), spec[2])) end
        s.watch = w
    end
    return s
end

-- ------------------------------------------------------------------ commands

local function split(line)
    local out = {}
    for part in (line .. "\t"):gmatch("([^\t]*)\t") do out[#out + 1] = part end
    return out
end

local function parseValue(cur, text)
    if type(cur) == "boolean" then return text == "1" or text == "true" end
    if type(cur) == "number" then return tonumber(text) end
    return tonumber(text) or text
end

local function dumpProps(name, obj, out)
    if not valid(obj) then out[#out + 1] = "# " .. name .. ": not found"; return end
    out[#out + 1] = "# " .. name .. " = " .. (try(function() return obj:GetFullName() end) or "?")
    local cls = try(function() return obj:GetClass() end)
    local depth = 0
    while valid(cls) and depth < 3 do
        local cname = try(function() return cls:GetFName():ToString() end) or "?"
        if not cname:match("_C$") then break end
        cls:ForEachProperty(function(prop)
            local pname = prop:GetFName():ToString()
            local ptype = try(function() return prop:GetClass():GetFName():ToString() end) or "?"
            local v = plain(get(obj, pname))
            out[#out + 1] = string.format("%s.%s\t%s\t%s", name, pname, ptype, v == nil and "" or tostring(v))
        end)
        cls = try(function() return cls:GetSuperStruct() end)
        depth = depth + 1
    end
end

local ROOTS = { "gm", "panels", "clock", "save", "power", "player", "car" }

local function run(args)
    local verb = args[2]
    if verb == "ping" then return "pong" end
    if verb == "set" or verb == "add" then
        local obj = root(args[3])
        if not valid(obj) then return "no object " .. tostring(args[3]) end
        local cur = get(obj, args[4])
        if cur == nil then return "no property " .. tostring(args[4]) end
        local v
        if verb == "add" then
            if type(cur) ~= "number" then return args[4] .. " is not a number" end
            v = cur + (tonumber(args[5]) or 0)
            local lo, hi = tonumber(args[6]), tonumber(args[7])
            if lo and v < lo then v = lo end
            if hi and v > hi then v = hi end
        else
            v = parseValue(cur, args[5] or "")
        end
        local ok, err = pcall(function() obj[args[4]] = v end)
        if not ok then return "set failed: " .. tostring(err) end
        return args[3] .. "." .. args[4] .. " = " .. tostring(plain(get(obj, args[4])))
    end
    if verb == "call" then
        local obj = root(args[3])
        if not valid(obj) then return "no object " .. tostring(args[3]) end
        local ok, err = pcall(function() obj[args[4]](obj) end)
        return ok and ("called " .. args[4]) or ("call failed: " .. tostring(err))
    end
    if verb == "knob" then return knob(args[3], args[4]) end
    if verb == "aim" then return aimAt(args[3]) end
    if verb == "unaim" then return unaim() end
    if verb == "watch" then
        watch = {}
        for i = 3, #args do
            local r, p = args[i]:match("^(%w+)%.(.+)$")
            if r then watch[args[i]] = { r, p } end
        end
        return "watching " .. (#args - 2)
    end
    if verb == "dump" then
        local out = { "# ThorLink property dump, mod v" .. VERSION }
        for _, r in ipairs(ROOTS) do dumpProps(r, root(r), out) end
        writeAtomic("dump.txt", table.concat(out, "\n") .. "\n")
        return "dump.txt written (" .. #out .. " lines)"
    end
    return "unknown command " .. tostring(verb)
end

-- ------------------------------------------------------------------ main loop

-- The game thread only reads and sets properties. File IO and JSON work happen on UE4SS's
-- async thread: on the Thor the game folder sits on Android's FUSE storage behind Wine and
-- Box64/FEX, so a write there must never stall a frame.
local busy = false
local pending = nil          -- command lines read from cmd.txt, run on the game thread
local snapshot = nil         -- state read on the game thread, written out here
local lastBody, lastWrite = nil, -100
local HEARTBEAT = 5          -- ticks: rewrite at least once a second so the app sees we're alive

local function readCommandLines()
    local f = io.open(LINK .. "cmd.txt", "r")
    if not f then return nil end
    local text = f:read("a")
    f:close()
    if not text or text == "" then return nil end
    local lines = {}
    for line in text:gmatch("[^\n]+") do
        local args = split((line:gsub("\r$", "")))
        local seq = tonumber(args[1])
        if seq and seq > ack then lines[#lines + 1] = { seq, args } end
    end
    return #lines > 0 and lines or nil
end

local function gameStep()
    tick = tick + 1
    if pending then
        for _, c in ipairs(pending) do
            if c[1] > ack then
                local ok, res = pcall(run, c[2])
                ack = c[1]
                addLog(c[1] .. " " .. (ok and tostring(res) or ("error: " .. tostring(res))))
            end
        end
        pending = nil
    end
    local ok, s = pcall(readState)
    if not ok then s = { mod = VERSION, tick = tick, ack = ack, log = log, error = tostring(s) } end
    snapshot = s
end

local function flush()
    local s = snapshot
    if not s then return end
    snapshot = nil
    local t = s.tick
    s.tick = nil
    local body = json(s)
    if body ~= lastBody or t - lastWrite >= HEARTBEAT then
        s.tick = t
        writeAtomic("state.json", json(s))
        lastBody, lastWrite = body, t
    end
end

LoopAsync(TICK_MS, function()
    if not busy then
        pcall(flush)
        local ok, lines = pcall(readCommandLines)
        if ok then pending = lines end
        busy = true
        ExecuteInGameThread(function()
            pcall(gameStep)
            busy = false
        end)
    end
    return false
end)

print("[ThorLink] v" .. VERSION .. " running, link folder " .. LINK .. "\n")
