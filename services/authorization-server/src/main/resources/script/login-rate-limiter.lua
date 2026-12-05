local key = KEYS[1]
local window_millis = ARGV[1]
local max_attempts = tonumber(ARGV[2])
local attempts = redis.call('INCR', key)

--if this is first attempt, give counter lifetime of window_millis
if attempts == 1 then
    redis.call('PEXPIRE', key, window_millis)
end

--if count exceeds maximum count in current window, return remaining lifetime in milliseconds
if attempts > max_attempts then
    local retry_after_millis = redis.call('PTTL', key)
    return math.max(retry_after_millis, 1)
end

return 0
