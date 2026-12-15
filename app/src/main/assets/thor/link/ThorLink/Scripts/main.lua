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

local VERSION = 1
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

local function readState()
    local gm = gamemode()
    local s = { mod = VERSION, tick = tick, ack = ack, log = log, game = gm ~= nil }
    if not gm then return s end

    local panels = get(gm, "analogPanels")
    s.download = {
        active = bool(panels, "active_download"), progress = num(panels, "DL_downloading"),
        fr = num(panels, "DL_frData"), po = num(panels, "DL_poData"),
        frOffset = num(panels, "DL_FrFilterOffset"), poOffset = num(panels, "DL_poFilterOffset"),
        frFilter = bool(panels, "DL_activeFrFilter"), poFilter = bool(panels, "DL_activePoFilter"),
        polarityDir = num(panels, "DL_PolarityDir"), detect = num(panels, "DL_resDetecPercent"),
        speed = num(panels, "DL_downloadSpeed"),
    }
    s.process = {
        active = bool(panels, "active_comp"), progress = num(panels, "comp_progress"),
        decoding = bool(panels, "comp_isDecodeActive"), level = num(panels, "comp_maxLevel"),
        downloading = num(panels, "comp_downloading"),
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
    if valid(p) then
        local loc = try(function() return p:K2_GetActorLocation() end)
        local rot = try(function() return p:K2_GetActorRotation() end)
        s.player = vec(loc) or {}
        s.player.yaw = rot and try(function() return rot.Yaw end)
        s.player.dead = bool(p, "dead")
    end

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
