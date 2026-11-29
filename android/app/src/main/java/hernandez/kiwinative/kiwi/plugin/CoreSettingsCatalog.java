package hernandez.kiwinative.kiwi.plugin;

/**
 * Every setting Kiwi Core has that a player may change, by section, as Settings › Kiwi Core lists them: its key (the name the library stores it under), its kind,
 * its words and its choices or range. Generated from the library's own settings list; the values are the library's own, so a setting nobody changed is not written
 * and the library's default stands (CoreSettings). Plain Java, no Android.
 */
public final class CoreSettingsCatalog {
    private CoreSettingsCatalog() {}

    public static final int SWITCH = 0, CHOICE = 1, NUMBER = 2, TEXT = 3;

    public static final class Item {
        public final String section, group, key, title, description, units;
        public final int kind, min, max;
        /** A choice's words and the values stored for them (the same length), else null */
        public final String[] labels, values;
        Item(String section, String group, int kind, String key, String title, String description, int min, int max, String units, String[] labels, String[] values) {
            this.section = section; this.group = group; this.kind = kind; this.key = key; this.title = title; this.description = description;
            this.min = min; this.max = max; this.units = units; this.labels = labels; this.values = values;
        }
    }

    private static Item i(String section, String group, int kind, String key, String title, String description, int min, int max, String units, String[] labels, String[] values) {
        return new Item(section, group, kind, key, title, description, min, max, units, labels, values);
    }

    /** The sections in the order Settings shows them */
    public static final String[] SECTIONS = {"System", "Graphics", "Graphics, advanced", "Graphics, fixes", "Performance", "Applets", "Debug"};

    public static final Item[] ITEMS = {
            i("System", "", CHOICE, "language_index", "Emulated language", "", 0, 100, "", new String[] {"Português do Brasil", "British English", "Français canadien", "简体中文", "Nederlands", "English", "Français", "Deutsch", "Italiano", "日本語", "한국어", "Español latinoamericano", "Português", "Русский", "简体中文", "Español", "台湾", "正體中文", "Polska", "แบบไทย"}, new String[] {"17", "12", "13", "6", "8", "1", "2", "3", "4", "0", "7", "14", "9", "10", "15", "5", "11", "16", "18", "19"}),
            i("System", "", CHOICE, "region_index", "Emulated region", "", 0, 100, "", new String[] {"Australia", "China", "Europe", "Japan", "Korea", "Taiwan", "USA"}, new String[] {"3", "4", "2", "0", "5", "6", "1"}),
            i("System", "", TEXT, "device_name", "Device name", "", 0, 100, "", null, null),
            i("System", "", SWITCH, "custom_rtc_enabled", "Custom RTC", "Allows you to set a custom real-time clock separate from your current system time.", 0, 100, "", null, null),
            i("System", "", CHOICE, "memory_layout_mode", "Memory Layout", "(EXPERIMENTAL) Change the emulated memory layout. This setting will not increase performance, but may help with games utilizing high resolutions via mods. Do not use on phones with 8GB of RAM or less. Only works on the Dynarmic (JIT) backend.", 0, 100, "", new String[] {"4GB (Recommended)", "6GB (Unsafe)", "8GB (Unsafe)"}, new String[] {"0", "1", "2"}),
            i("System", "Audio", CHOICE, "output_engine", "Output engine", "", 0, 100, "", new String[] {"Auto", "cubeb", "Null"}, new String[] {"0", "1", "3"}),
            i("System", "Audio", NUMBER, "volume", "Volume", "Specifies the volume of audio output.", 0, 100, "%", null, null),
            i("System", "Quick save", CHOICE, "quick_save_slots", "Quick saves to keep", "How many quick saves to keep. Each one takes 1 to 2 GB of storage.", 0, 100, "", new String[] {"1", "2", "3", "4"}, new String[] {"1", "2", "3", "4"}),
            i("System", "Applets", CHOICE, "swkbd_applet_mode", "Software Keyboard", "", 0, 100, "", new String[] {"Custom Frontend", "Real Applet"}, new String[] {"0", "1"}),
            i("System", "Applets", SWITCH, "enable_overlay", "Enable Overlay Applet", "Enables Horizon's built-in overlay applet. Press and hold the home button for 1 second to show it.", 0, 100, "", null, null),
            i("Graphics", "", CHOICE, "use_docked_mode", "Console mode", "Docked draws at the docked resolution and gives games the docked picture; handheld draws at the handheld one.", 0, 100, "", new String[] {"Handheld", "Docked"}, new String[] {"0", "1"}),
            i("Graphics", "", CHOICE, "resolution_setup", "Resolution (Handheld/Docked)", "", 0, 100, "", new String[] {"0.25X (180p/270p)", "0.5X (360p/540p)", "0.75X (540p/810p)", "1X (720p/1080p)", "1.25X (900p/1350p)", "1.5X (1080p/1620p)", "2X (1440p/2160p) (Slow)", "3X (2160p/3240p) (Slow)", "4X (2880p/4320p) (Slow)"}, new String[] {"0", "1", "2", "3", "4", "5", "6", "7", "8"}),
            i("Graphics", "", CHOICE, "scaling_filter", "Window adapting filter", "", 0, 100, "", new String[] {"Nearest Neighbor", "Bilinear", "Bicubic", "Gaussian", "Lanczos", "ScaleForce", "AMD FidelityFX Super Resolution", "Area", "MMPX", "Zero-Tangent", "B-Spline", "Mitchell", "Spline-1", "Snapdragon GSR", "Snapdragon GSR EdgeDir"}, new String[] {"0", "1", "2", "3", "4", "5", "6", "7", "8", "9", "10", "11", "12", "13", "14"}),
            i("Graphics", "", NUMBER, "fsr_sharpening_slider", "FSR/SGSR sharpness", "Determines how sharpened the image will look while using FSR or SGSR filters", 0, 200, "%", null, null),
            i("Graphics", "", CHOICE, "anti_aliasing", "Anti-aliasing method", "", 0, 100, "", new String[] {"None", "FXAA", "SMAA"}, new String[] {"0", "1", "2"}),
            i("Graphics", "", CHOICE, "max_anisotropy", "Anisotropic filtering", "Improves the quality of textures when viewed at oblique angles", 0, 100, "", new String[] {"Auto", "Default", "x2", "x4", "x8", "x16"}, new String[] {"0", "1", "2", "3", "4", "5"}),
            i("Graphics", "", CHOICE, "use_vsync", "VSync mode", "", 0, 100, "", new String[] {"Immediate (Off)", "Mailbox", "FIFO (On)", "FIFO Relaxed"}, new String[] {"0", "1", "2", "3"}),
            i("Graphics", "", CHOICE, "aspect_ratio", "Aspect ratio", "To get rid of the side bars, choose \"Fill the screen\". Games draw a 16:9 picture, so it gets stretched unless you install the game's widescreen mod.", 0, 100, "", new String[] {"16:9", "4:3", "21:9", "16:10", "Fill the screen (stretch)"}, new String[] {"0", "1", "2", "3", "4"}),
            i("Graphics", "", CHOICE, "gpu_accuracy", "GPU Mode", "Controls the GPU emulation mode. Most games render fine with Fast, but Accurate is still required for some. Particles tend to only render correctly with Accurate mode.", 0, 100, "", new String[] {"Fast", "Accurate"}, new String[] {"0", "1"}),
            i("Graphics", "", SWITCH, "use_asynchronous_shaders", "Use asynchronous shaders", "Compiles shaders asynchronously. This may reduce stutters but may also introduce glitches.", 0, 100, "", null, null),
            i("Graphics, advanced", "", CHOICE, "dma_accuracy", "DMA Accuracy", "Controls the DMA precision accuracy. Safe precision can fix issues in some games, but it can also impact performance in some cases. If unsure, leave this on Default.", 0, 100, "", new String[] {"Default", "Unsafe", "Safe"}, new String[] {"0", "1", "2"}),
            i("Graphics, advanced", "", CHOICE, "vram_usage_mode", "VRAM Usage Mode", "Control how aggressively the emulator allocates and frees GPU memory.", 0, 100, "", new String[] {"Conservative", "Aggressive"}, new String[] {"0", "1"}),
            i("Graphics, advanced", "", CHOICE, "accelerate_astc", "ASTC Decoding Method", "Pick how ASTC-compressed textures are decoded for rendering: CPU (slow, safe), GPU (fast, recommended), or CPU Async (no stutters, may cause issues)", 0, 100, "", new String[] {"CPU", "GPU", "CPU Async"}, new String[] {"0", "1", "2"}),
            i("Graphics, advanced", "", SWITCH, "bcn_astc_recompression", "Recompress BCn textures", "On GPUs without BCn support (Mali, Xclipse), stores BC1, BC2, BC3 and BC7 textures as ASTC, and BC4 and BC5 as EAC, instead of uncompressed. Uses 2 to 8 times less memory in games that rely on them; fine details can look slightly softer. It does nothing on GPUs that support BCn.", 0, 100, "", null, null),
            i("Graphics, advanced", "", CHOICE, "nvdec_emulation", "NVDEC Emulation", "Change to CPU if a crash occurs on cinematics.", 0, 100, "", new String[] {"None", "CPU", "GPU"}, new String[] {"0", "1", "2"}),
            i("Graphics, advanced", "Shaders", SWITCH, "use_disk_shader_cache", "Disk shader cache", "Reduces stuttering by locally storing and loading generated shaders.", 0, 100, "", null, null),
            i("Graphics, advanced", "Shaders", NUMBER, "pipeline_worker_count", "Pipeline Worker Threads", "Manage the amount of cores used for building Vulkan pipelines, the higher value will improve pipeline compilation performance but temperatures will increase as well.", 2, 8, "cores", null, null),
            i("Graphics, advanced", "Synchronization", SWITCH, "use_asynchronous_gpu_emulation", "GPU async emulation", "This hack can increase performance by running GPU emulation asynchronously at the cost of graphical issues and increased crash rates by timing-related operations.", 0, 100, "", null, null),
            i("Graphics, advanced", "Synchronization", SWITCH, "async_presentation", "Asynchronous presentation", "This hack can increase performance by moving presentation to a separate CPU thread at the cost of graphical issues.", 0, 100, "", null, null),
            i("Graphics, advanced", "Synchronization", SWITCH, "sync_memory_operations", "Sync Memory Operations", "Ensures data consistency between compute and memory operations. This option should fix issues in some games, but may also reduce performance in some cases. Unreal Engine 4 games often see the most significant changes thereof.", 0, 100, "", null, null),
            i("Graphics, advanced", "Synchronization", SWITCH, "gpu_fence_immediate", "Immediate GPU fences", "For advanced users. Tells the game its GPU work is done as soon as it is queued, without waiting for the GPU. Can raise FPS in some games, but others flicker or show broken objects. Turn it on only for the game that needs it, from its own settings.", 0, 100, "", null, null),
            i("Graphics, advanced", "Synchronization", SWITCH, "enable_buffer_history", "Enable buffer history", "Enables access to previous buffer states. This option may improve rendering quality and performance consistency in some games.", 0, 100, "", null, null),
            i("Graphics, advanced", "Synchronization", SWITCH, "enable_gpu_buffer_readback", "Enable GPU Buffer Readback", "Preserves GPU-modified buffer data by reading it back before uploads. Some games require this to render certain effects properly. May cause issues if the hardware cannot handle the additional workload.", 0, 100, "", null, null),
            i("Graphics, advanced", "Synchronization", SWITCH, "use_optimized_vertex_buffers", "Optimized Vertex Buffers", "Enables optimized vertex buffer binding for improved performance. Requires Mesa 26.0+ Turnip drivers/ QCOM drivers. Will crash on older Turnip drivers (25.3 and below).", 0, 100, "", null, null),
            i("Graphics, advanced", "Synchronization", SWITCH, "force_max_clock", "Force maximum clocks (Adreno only)", "Forces the GPU to run at the maximum possible clocks (thermal constraints will still be applied).", 0, 100, "", null, null),
            i("Graphics, advanced", "Extensions", CHOICE, "dyna_state", "Extended Dynamic State", "Controls the number of features that can be used in ExtendedDynamicState (EDS). The higher value will allow to reduce the amount of pipeline compilations based on the dynamic state supported by driver.", 0, 100, "", new String[] {"Disabled", "ExtendedDynamicState 1", "ExtendedDynamicState 2", "ExtendedDynamicState 3"}, new String[] {"0", "1", "2", "3"}),
            i("Graphics, advanced", "Extensions", SWITCH, "vertex_input_dynamic_state", "Vertex Input Dynamic State", "Enabling this feature allows for more flexible vertex input handling, potentially reducing pipeline compilation time in vertex/buffer.", 0, 100, "", null, null),
            i("Graphics, advanced", "Extensions", NUMBER, "sample_shading_fraction", "Sample Shading", "Allows the fragment shader to execute per sample in a multi-sampled fragment instead once per fragment. Improves graphics quality at the cost of some performance.", 0, 100, "%", null, null),
            i("Graphics, fixes", "", SWITCH, "fix_bloom_effects", "Fix Bloom Effects", "Reduces bloom blur in LA/EOW (Adreno A6XX - A7XX/ Turnip), removes bloom in Burnout. Warning: may cause graphical artifacts in other games.", 0, 100, "", null, null),
            i("Graphics, fixes", "", SWITCH, "rescale_hack", "Enable Legacy Rescale Pass", "Enables a legacy handling for the rescale configuration pass for games by using a quick rescale path", 0, 100, "", null, null),
            i("Graphics, fixes", "", SWITCH, "emulate_bgr565", "Emulate BGR565", "Fixes problems with inverted colors in games or strange artifacts or strange shadows.", 0, 100, "", null, null),
            i("Graphics, fixes", "", SWITCH, "skip_cpu_inner_invalidation", "Skip CPU Inner Invalidation", "Skips certain CPU-side cache invalidations during memory updates, reducing CPU usage and improving it's performance. This may cause glitches or crashes on some games.", 0, 100, "", null, null),
            i("Performance", "Speed limit", SWITCH, "use_speed_limit", "Limit speed", "Limits emulation speed to a specified percentage of normal speed.", 0, 100, "", null, null),
            i("Performance", "Speed limit", NUMBER, "speed_limit", "Limit speed percent", "Specifies the percentage to limit emulation speed. 100% is the normal speed. Values higher or lower will increase or decrease the speed limit.", 1, 400, "%", null, null),
            i("Performance", "Speed limit", NUMBER, "turbo_speed_limit", "Turbo speed", "When Turbo Mode is enabled, emulation will run at this speed.", 1, 400, "%", null, null),
            i("Performance", "Speed limit", NUMBER, "slow_speed_limit", "Slow speed", "When Slow Mode is enabled, emulation will run at this speed.", 1, 400, "%", null, null),
            i("Performance", "Clocks", CHOICE, "fast_cpu_time", "CPU Clocks", "Raises the clock the emulated CPU reports, which removes some FPS limiters. Weaker CPUs may see reduced performance, and certain games may behave improperly.", 0, 100, "", new String[] {"Normal", "Boost", "Overclock"}, new String[] {"0", "1", "2"}),
            i("Performance", "Clocks", CHOICE, "fast_gpu_time", "GPU Clocks", "Makes the game believe GPU work finishes faster than it does, so it stops lowering resolution and render distance to fit the Switch's clocks.", 0, 100, "", new String[] {"Normal", "Boost", "Overclock"}, new String[] {"0", "1", "2"}),
            i("Performance", "Clocks", SWITCH, "sync_core_speed", "Synchronize Core Speed", "Synchronize the core tick speed to the maximum speed percentage to improve performance without altering the game's actual speed.", 0, 100, "", null, null),
            i("Performance", "Clocks", SWITCH, "use_custom_cpu_ticks", "Custom CPU Ticks", "Set a custom value of CPU ticks. Higher values can increase performance, but may also cause the game to freeze. A range of 77–21000 is recommended.", 0, 100, "", null, null),
            i("Performance", "Clocks", NUMBER, "cpu_ticks", "Ticks", "", 77, 65535, "", null, null),
            i("Applets", "", SWITCH, "airplane_mode", "Airplane Mode", "Passes Airplane Mode to the Switch OS", 0, 100, "", null, null),
            i("Debug", "GPU", CHOICE, "backend", "API", "", 0, 100, "", new String[] {"Vulkan", "None"}, new String[] {"1", "2"}),
            i("Debug", "GPU", SWITCH, "debug", "Graphics debugging", "Sets the graphics API to a slow debugging mode.", 0, 100, "", null, null),
            i("Debug", "GPU", SWITCH, "patch_old_qcom_drivers", "BCn Texture Patching", "Override automatic BCn texture format detection on Adreno GPUs. Normally auto-detected based on Android version (enabled on API 28+).", 0, 100, "", null, null),
            i("Debug", "GPU", SWITCH, "disable_buffer_reorder", "Disable Buffer Reorder", "When checked, disables reordering of mapped memory uploads which allows to associate uploads with specific draws. May reduce performance in some cases.", 0, 100, "", null, null),
            i("Debug", "CPU", CHOICE, "cpu_backend", "CPU backend", "", 0, 100, "", new String[] {"Dynarmic (JIT)", "NCE"}, new String[] {"0", "1"}),
            i("Debug", "CPU", CHOICE, "cpu_accuracy", "CPU accuracy", "", 0, 100, "", new String[] {"Auto", "Accurate", "Unsafe", "Paranoid", "Debugging"}, new String[] {"0", "1", "2", "3", "4"}),
            i("Debug", "CPU", SWITCH, "use_auto_stub", "Use Auto Stub", "Automatically stub missing services and functions. This may improve compatibility but can cause crashes and stability issues.", 0, 100, "", null, null),
            i("Debug", "CPU", SWITCH, "cpuopt_unsafe_host_mmu", "Enable Host MMU Emulation", "This optimization speeds up memory accesses by the guest program. Enabling it causes guest memory reads/writes to be done directly into memory and make use of Host's MMU. Disabling this forces all memory accesses to use Software MMU Emulation.", 0, 100, "", null, null),
            i("Debug", "Logging", SWITCH, "flush_line", "Flush debug logs by line", "Flushes debugging logs on each line written, making debugging easier in cases of crashing or freezing.", 0, 100, "", null, null),
            i("Debug", "Logging", SWITCH, "extended_logging", "Enable extended logging", "Increases the maximum log file size from 100 MiB to 1 GiB.", 0, 100, "", null, null),
            i("Debug", "Logging", TEXT, "log_filter", "Log filter", "Controls Kiwi Core's log categories. Example: *:Info Service.LM:Debug", 0, 100, "", null, null),
            i("Debug", "General", NUMBER, "debug_knobs", "Debug knobs", "For development use only.", 0, 65535, "", null, null),
            i("Debug", "General", TEXT, "program_args", "Homebrew Args", "Command-line arguments passed to homebrew at launch (e.g. -noglsl).", 0, 100, "", null, null),
            i("Debug", "GPU Logging", CHOICE, "gpu_log_level", "Log Level", "Detail level for GPU logs (higher = more detail, more overhead)", 0, 100, "", new String[] {"Off", "Errors Only", "Standard", "Verbose", "All"}, new String[] {"0", "1", "2", "3", "4"}),
            i("Debug", "GPU Logging", SWITCH, "gpu_log_vulkan_calls", "Log Vulkan API Calls", "Track all Vulkan API calls in ring buffer", 0, 100, "", null, null),
            i("Debug", "GPU Logging", SWITCH, "dump_guest_shaders", "Dump Guest (Maxwell) Shaders", "Save Maxwell guest shader bytecode files (*.ash) to dump folder. Inspect with nvdisasm.", 0, 100, "", null, null),
            i("Debug", "GPU Logging", SWITCH, "gpu_log_shader_dumps", "Dump SPIR-V Shaders", "Save recompiled SPIR-V binaries (.spv) to dump folder. Inspect with spirv-dis/spirv-cross/spirv-val.", 0, 100, "", null, null),
            i("Debug", "GPU Logging", SWITCH, "dump_macros", "Dump Maxwell Macros", "Save Maxwell macro program files (*.macro) to dump folder. Inspect with envydis.", 0, 100, "", null, null),
            i("Debug", "GPU Logging", SWITCH, "gpu_log_memory_tracking", "Track GPU Memory", "Monitor GPU memory allocations and deallocations", 0, 100, "", null, null),
            i("Debug", "GPU Logging", SWITCH, "gpu_log_driver_debug", "Driver Debug Info", "Capture driver-specific debug information (Turnip breadcrumbs, etc.)", 0, 100, "", null, null),
            i("Debug", "GPU Logging", NUMBER, "gpu_log_ring_buffer_size", "Ring Buffer Size", "Number of recent Vulkan calls to track (default: 512)", 64, 4096, "", null, null),
    };
}
