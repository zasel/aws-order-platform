package com.example.orders;

import com.amazonaws.services.lambda.runtime.Context;
import java.util.LinkedHashMap;
import java.util.Map;

final class WorkerLog {
    static void write(Context context, String operation, Map<String, String> identifiers, Exception error) {
        try {
            var fields = new LinkedHashMap<String, Object>();
            fields.put("level", error == null ? "INFO" : "ERROR");
            fields.put("requestId", context.getAwsRequestId());
            fields.put("operation", operation);
            fields.putAll(identifiers);
            if (error != null) fields.put("errorType", error.getClass().getSimpleName());
            context.getLogger().log(Http.JSON.writeValueAsString(fields) + "\n");
        } catch (Exception ignored) { /* Logs must not change message acknowledgement. */ }
    }
}
