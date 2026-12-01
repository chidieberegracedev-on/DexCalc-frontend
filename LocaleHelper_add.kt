    fun translateDynamic(context: Context, text: String): String {
        if (text.isBlank()) return text
        val resName = "dyn_" + text.lowercase()
            .replace(Regex("[^a-z0-9]"), "_")
            .replace(Regex("_+"), "_")
            .trim('_')
        val resId = context.resources.getIdentifier(resName, "string", context.packageName)
        if (resId != 0) {
            return context.getString(resId)
        }
        return text
    }
