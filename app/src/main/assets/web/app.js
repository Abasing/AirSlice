(function () {
    // Internationalization (i18n) Translations Dictionary
    const I18N = {
        en: {
            wifiRouter: 'Wi-Fi Router',
            hotspotTurbo: 'Hotspot',
            usbTethering: 'USB Tethering',
            checking: 'Checking…',
            cameraFront: 'front',
            cameraBack: 'back',
            cameraStarting: 'Starting the camera…',
            cameraMirror: 'Mirror',
            cameraFit: 'Fit',
            cameraFill: 'Fill',
            cameraUseBack: 'Use back',
            cameraUseFront: 'Use front',
            cameraTorch: 'Torch',
            cameraConnecting: 'Connecting…',
            cameraConnectingHint: 'Asking the phone for the camera stream.',
            cameraDisconnectedTitle: 'Camera disconnected',
            cameraDisconnectedHint: 'The camera stream ended. Check Live Camera on the phone, then retry.',
            cameraStoppedTitle: 'Live Camera is off',
            cameraOffHint: 'Tap Start Live Camera in the AirSlice app on your phone.',
            subtitleTrackLabel: 'Subtitle Track',
            subtitleOff: 'Off',
            subtitleLoadFile: 'Load subtitle file…',
            subtitlePick: 'Subtitles',
            subtitleInvalid: 'Not a subtitle file (.srt, .vtt, .ass, .ssa)',
            audioTrackLabel: 'Audio Track',
            upload: 'Upload',
            uploadAskingHost: 'Asking the host to accept this file…',
            uploadHostApproved: 'Host approved — uploading…',
            uploadDeniedByHost: 'The host declined this file',
            uploadsBlockedByHost: 'The host is not accepting files — allow this device on the phone first',
            uploadApprovalTimeout: 'The host did not respond in time',
            downloadFolder: 'Download Folder',
            downloadFolderTooltip: 'Download current folder as a compressed ZIP file',
            searchPlaceholder: 'Filter files in current folder…',
            storageLoading: 'Loading storage…',
            storageFormat: (free, total) => `Free: ${free} / Total: ${total}`,
            storageHome: 'Storage Home',
            internalStorage: 'Internal',
            permLimitedTitle: 'Phone storage access is limited',
            permLimitedBody: 'Open AirSlice on the phone and allow All Files Access — until then only media files the phone has indexed appear here. This view recovers by itself once access is granted, just tap Refresh.',
            storageLockedTitle: 'Phone storage is locked',
            storageLockedBody: 'AirSlice on the phone does not have All Files Access, so no folders can be listed. On the phone: open AirSlice → allow the storage permission (All Files Access) → stop the server and start it again, then refresh this page.',
            scanBlockedTitle: 'The phone refused the folder scan',
            scanBlockedBody: 'Storage permission is granted, but Android denied the actual scan (an OEM storage quirk that appears on some devices). On the phone: stop the AirSlice server and start it again, then refresh this page. If it persists, restart the phone once — the permission then binds properly.',
            emptyListingTitle: 'The phone sent an empty listing',
            emptyListingBody: 'The phone answered the folder request with zero items. AirSlice keeps rescanning automatically — if files still do not appear, check the phone app: is the server running, and does its own dashboard show files?',
            diagHost: 'Served by',
            diagScan: 'Host scan self-check',
            diagAccess: 'Host storage access',
            diagShared: 'Host shared folders',
            diagFolder: 'Requested folder',
            diagOk: 'healthy',
            diagBroken: 'broken',
            diagGranted: 'granted',
            diagNotGranted: 'NOT granted',
            diagNone: 'none (whole storage)',
            diagCount: (n) => `${n} folder${n === 1 ? '' : 's'}`,
            diagCode: 'Host diagnostic code',
            probesTitle: 'Shared folder check',
            probeOk: 'readable',
            probeStatOnly: 'visible to stat only',
            probeDenied: 'BLOCKED by the system',
            probeInvalid: 'invalid path',
            alreadyPaired: (device) => `Already paired with ${device} — no PIN needed`,
            pairingClose: 'Close',
            scopeInvalidTitle: 'Shared folders are gone',
            scopeInvalidBody: 'The phone is sharing selected folders, but none of them can be read anymore (renamed, moved, or storage was remounted). Open AirSlice on the phone → Settings → Shared folders and re-pick them, then refresh this page.',
            serverErrorTitle: 'The phone could not open this folder',
            serverErrorBody: (status, detail) => `The phone answered with an error${detail ? `: ${detail}` : ` (HTTP ${status})`}. This is not a connection problem — tap Retry to try again.`,
            retryNow: 'Retry',
            streamTruncated: 'The folder listing was cut off mid-transfer — refreshing automatically…',
            wireCutTitle: 'The listing was cut off in transfer',
            wireCutBody: (got, want) => `The phone reports ${want} item${want === 1 ? '' : 's'} but only ${got} arrived over the network — something between the phone and this browser is cutting the response (router or antivirus HTTP scanning). AirSlice keeps retrying automatically.`,
            wireCutHostSkipped: (want) => `The phone scanned ${want} item${want === 1 ? '' : 's'} but sent none of them over the network — the listing broke inside the phone itself, not on your network. AirSlice keeps retrying automatically.`,
            wireCutMalformed: (sent, got, bad, sample, glueRecovered, sampleLength) => `${bad} of ${sent} listing line${sent === 1 ? '' : 's'} could not be read by this browser even after record recovery${got ? ` (${got} arrived fine)` : ''} — the response reached this browser but was rewritten in transit (router or antivirus HTTP scanning strips the record separators). AirSlice recovers glued records automatically and keeps retrying.${sampleLength ? ` The unreadable data was ${sampleLength} characters long.` : ''}${sample ? ` First unreadable line (preview): ${sample}` : ''}`,
            wireCutMidCut: (sent, got, want) => `The phone scanned ${want} item${want === 1 ? '' : 's'} and sent ${sent}, but only ${got} arrived — something between the phone and this browser is dropping the middle of the response (router or antivirus HTTP scanning). AirSlice keeps retrying automatically.`,
            parentFolder: 'Parent Folder',
            todayLabel: 'Today',
            yesterdayLabel: 'Yesterday',
            directory: 'Directory',
            folder: 'Folder',
            emptyFolder: 'This folder is empty',
            offlineBadge: 'Disconnected',
            reconnectingBadge: 'Reconnecting…',
            reconnectingNow: 'Connection lost — reconnecting automatically. Your library stays right where it is.',
            offlineCached: 'Offline — showing the folder you already loaded',
            noMatchQuery: (q) => `No files matching "${q}"`,
            scanningFolder: 'Scanning folder content…',
            sortName: 'Sort by Name',
            sortModified: 'Sort by Modified',
            sortAccessed: 'Sort by Accessed',
            sortSize: 'Sort by Size',
            selectAll: 'Select All',
            deselectAll: 'Deselect All',
            itemsBadge: (n) => `${n} items`,
            selectedBadge: (n) => `${n} selected`,
            downloadSelectedZip: 'Download ZIP',
            clearSelection: 'Clear',
            view: 'Open',
            downloadFile: 'Download file',
            confirmDownloadZipTitle: 'Download Folder as ZIP?',
            confirmDownloadZipPrompt: (name) => `Download <strong>"${name}"</strong>?<br><br><div class="confirm-warning-box"><strong>Folder archive:</strong> everything inside this folder will be packaged into a single ZIP file. Large videos or photos may take a while.</div>`,
            cancel: 'Cancel',
            downloadZipBtn: 'Download ZIP',
            preparingDownloadToast: 'Preparing download…',
            streamingZipToast: 'Streaming ZIP archive download… please wait.',
            streamingBatchToast: (n) => `Streaming ZIP archive of ${n} items… please wait.`,
            uploadingFile: 'Uploading file…',
            startingUpload: 'Starting upload…',
            uploadComplete: 'Upload complete',
            uploadFailed: 'Upload failed',
            dropOverlayTitle: 'Drop files here to upload',
            dropOverlaySubtitle: 'Files stream directly into mobile flash storage at maximum Wi-Fi speed',
            pinTitle: 'AirSlice Pairing',
            pinSubtitle: 'Request 1-Tap approval on the phone, or enter the 4-digit PIN shown on screen.',
            requestApproval: 'Request 1-Tap Approval',
            sendingRequest: 'Sending…',
            waitingApproval: 'Waiting for approval on the phone…',
            approved: 'Connection approved',
            declined: 'Connection declined on the phone',
            requestFailed: 'Request failed',
            pinDivider: 'or enter PIN code',
            submitPin: 'Submit PIN',
            enter4DigitPin: 'Please enter a 4-digit PIN code.',
            invalidPin: 'Invalid 4-digit PIN code.',
            deviceBlocked: 'This device has been blocked by the host. Ask them to unblock it, then refresh this page.',
            authenticating: 'Authenticating…',
            connectionError: (msg) => msg ? `Connection error: ${msg}` : 'Connection error',
            openTab: 'Open Tab',
            filePreview: 'File Preview',
            downloadBtnText: 'Download',
            footerInfo: 'AirSlice • Direct local streaming',
            metaHeading: 'Details',
            metaName: 'Name',
            metaSize: 'Size',
            metaMime: 'Type',
            metaModified: 'Modified',
            metaPath: 'Path',
            audioTrackStream: 'Audio Track Stream',
            openedAgo: (t) => `Opened ${t}`,
            modifiedOn: (d) => `Modified ${d}`,
            justNow: 'just now',
            minutesAgo: (m) => `${m}m ago`,
            hoursAgo: (h) => `${h}h ago`,
            daysAgo: (d) => `${d}d ago`,
            recently: 'recently',
            folderLoadFailed: (msg) => `Couldn't load this folder: ${msg}`,
            folderLoadHint: 'Check that the server is still running on the phone and that you are on the same connection, then retry.',
            retryLoad: 'Retry',
            sourceResolutionBadge: (w, h) => `Source ${w}×${h}`,
            codecUnsupportedWarning: (codecName) => `This browser can't decode ${codecName} video — the picture may stay black while sound plays. Edge or Safari can decode it, or download the file to watch locally.`,
            playbackFailedWarning: 'Playback failed in this browser. The video codec is probably unsupported — try Edge or Safari, or download the file.',
            audioSwitchFailed: 'Audio track switch failed — reopening the video with the selected track…',
            audioTrackHint: (n) => `${n} audio tracks — this file switches tracks by reloading the stream`,
            filterAll: 'All',
            filterVideos: 'Videos',
            filterPhotos: 'Photos',
            filterAudio: 'Audio',
            filterFolders: 'Folders',
            searchPlaceholderLong: 'Search media & files…',
            searchingLive: 'Searching',
            searchInFolder: 'in this folder tree',
            searchNoMatches: (q) => `No matches for "${q}" in this folder tree`,
            filterNoMatches: (label) => `No ${label} found in this folder tree`,
            reconnectingAttempt: (n) => `Connection lost — retrying automatically (attempt ${n})…`,
            refreshView: 'Refresh this view',
            searchingScope: 'Searching in',
            audioTracksLocked: (tracks) => `This file has ${tracks} audio tracks, but browsers can only play the first one here. MP4 files support switching, or download the file to pick a track locally.`,
            audioPill: 'Audio',
            sortNameShort: 'Name',
            sortModifiedShort: 'Modified',
            sortSizeShort: 'Size'
        },
        ar: {
            wifiRouter: 'راوتر Wi-Fi',
            hotspotTurbo: 'نقطة اتصال',
            usbTethering: 'مشاركة عبر USB',
            checking: 'جارٍ الفحص…',
            cameraFront: 'أمامية',
            cameraBack: 'خلفية',
            cameraStarting: 'جارٍ تشغيل الكاميرا…',
            cameraMirror: 'انعكاس',
            cameraFit: 'احتواء',
            cameraFill: 'ملء',
            cameraUseBack: 'الخلفية',
            cameraUseFront: 'الأمامية',
            cameraTorch: 'مصباح',
            cameraConnecting: 'جارٍ الاتصال…',
            cameraConnectingHint: 'يطلب الكاميرا من الهاتف.',
            cameraDisconnectedTitle: 'انقطع اتصال الكاميرا',
            cameraDisconnectedHint: 'انتهى بث الكاميرا. تحقق من Live Camera في الهاتف ثم أعد المحاولة.',
            cameraStoppedTitle: 'Live Camera غير مفعّلة',
            cameraOffHint: 'اضغط بدء Live Camera في تطبيق AirSlice على هاتفك.',
            subtitleTrackLabel: 'مسار الترجمة',
            subtitleOff: 'إيقاف',
            subtitleLoadFile: 'تحميل ملف ترجمة…',
            subtitlePick: 'الترجمة',
            subtitleInvalid: 'ملف ليس ترجمة (.srt, .vtt, .ass, .ssa)',
            audioTrackLabel: 'مسار الصوت',
            upload: 'رفع',
            uploadAskingHost: 'بانتظار موافقة الهاتف على استلام الملف…',
            uploadHostApproved: 'وافق الهاتف — جارٍ الإرسال…',
            uploadDeniedByHost: 'رفض الهاتف هذا الملف',
            uploadsBlockedByHost: 'الهاتف لا يقبل الملفات — اسمح لهذا الجهاز من الهاتف أولًا',
            uploadApprovalTimeout: 'لم يستجب الهاتف في الوقت المناسب',
            downloadFolder: 'تحميل المجلد',
            downloadFolderTooltip: 'تحميل المجلد الحالي كملف مضغوط ZIP',
            searchPlaceholder: 'ابحث في المجلد الحالي…',
            storageLoading: 'جارٍ تحميل السعة التخزينية…',
            storageFormat: (free, total) => `المتاح: ${free} / الإجمالي: ${total}`,
            storageHome: 'الرئيسية',
            internalStorage: 'داخلي',
            permLimitedTitle: 'وصول التخزين محدود',
            permLimitedBody: 'افتح AirSlice على الهاتف واسمح بالوصول إلى جميع الملفات — حتى ذلك الحين تظهر هنا الملفات الوسائطية المفهرسة فقط. تستعيد هذه الشاشة نفسها تلقائيًا بعد منح الإذن، فقط اضغط تحديث.',
            storageLockedTitle: 'ذاكرة الهاتف مقفلة',
            storageLockedBody: 'لا يملك تطبيق AirSlice على الهاتف إذن الوصول إلى جميع الملفات، لذلك لا يمكن عرض أي مجلدات. على الهاتف: افتح AirSlice → اسمح بإذن التخزين (الوصول إلى جميع الملفات) → أوقف الخادم وشغّله من جديد، ثم حدّث هذه الصفحة.',
            scanBlockedTitle: 'رفض الهاتف قراءة المجلدات',
            scanBlockedBody: 'إذن التخزين ممنوح، لكن أندرويد رفض عملية المسح الفعلية (مشكلة معروفة في بعض هواتف الشركات المصنّعة). على الهاتف: أوقف خادم AirSlice وشغّله من جديد، ثم حدّث هذه الصفحة. إذا استمرت المشكلة أعد تشغيل الهاتف مرة واحدة حتى يثبت الإذن بشكل صحيح.',
            emptyListingTitle: 'أرسل الهاتف قائمة فارغة',
            emptyListingBody: 'أجاب الهاتف على طلب المجلد دون أي ملفات. يعيد AirSlice المسح تلقائيًا — إذا لم تظهر الملفات بعد، تحقق من تطبيق الهاتف: هل الخادم يعمل، وهل تظهر الملفات في لوحته؟',
            diagHost: 'الخادم',
            diagScan: 'فحص الذاكرة على الهاتف',
            diagAccess: 'وصول التخزين على الهاتف',
            diagShared: 'المجلدات المشتركة',
            diagFolder: 'المجلد المطلوب',
            diagOk: 'سليم',
            diagBroken: 'معطّل',
            diagGranted: 'ممنوح',
            diagNotGranted: 'غير ممنوح',
            diagNone: 'لا شيء (الذاكرة كاملة)',
            diagCount: (n) => `${n} مجلد`,
            diagCode: 'رمز تشخيص الهاتف',
            probesTitle: 'فحص المجلدات المشتركة',
            probeOk: 'قابل للقراءة',
            probeStatOnly: 'ظاهر بالفحص فقط',
            probeDenied: 'محجوب من النظام',
            probeInvalid: 'مسار غير صالح',
            alreadyPaired: (device) => `مرتبط بالفعل مع ${device} — لا حاجة إلى رمز PIN`,
            pairingClose: 'إغلاق',
            scopeInvalidTitle: 'المجلدات المشتركة لم تعد متوفرة',
            scopeInvalidBody: 'الهاتف يشارك مجلدات محددة، لكن لم يعد بإمكانه قراءة أيٍّ منها (أعيدت تسميتها أو نُقلت أو أعيد تحميل الذاكرة). افتح AirSlice على الهاتف → الإعدادات → المجلدات المشتركة وأعد اختيارها، ثم حدّث هذه الصفحة.',
            serverErrorTitle: 'لم يتمكن الهاتف من فتح هذا المجلد',
            serverErrorBody: (status, detail) => `أجاب الهاتف بخطأ${detail ? `: ${detail}` : ` (HTTP ${status})`}. هذه ليست مشكلة اتصال — اضغط إعادة المحاولة للمحاول مجددًا.`,
            retryNow: 'إعادة المحاولة',
            streamTruncated: 'انقطع عرض المجلدات أثناء النقل — سيتم التحديث تلقائيًا…',
            wireCutTitle: 'انقطعت القائمة أثناء النقل',
            wireCutBody: (got, want) => `يقول الهاتف إن فيه ${want} عنصر لكن وصل ${got} فقط عبر الشبكة — هناك شيء بين الهاتف والمتصفح يقطع الاستجابة (الراوتر أو فحص HTTP من مضاد الفيروسات). يعيد AirSlice المحاولة تلقائيًا.`,
            wireCutHostSkipped: (want) => `مسح الهاتف ${want} عنصرًا لكنه لم يرسل أيًّا منها عبر الشبكة — خلل القائمة داخل الهاتف نفسه وليس في شبكتك. يعيد AirSlice المحاولة تلقائيًا.`,
            wireCutMalformed: (sent, got, bad, sample, glueRecovered, sampleLength) => `لم يستطع المتصفح قراءة ${bad} من ${sent} سطرًا في القائمة حتى بعد محاولة الاسترجاع${got ? ` (${got} وصلت سليمة)` : ''} — الاستجابة وصلت المتصفح لكن شيئًا في الطريق أعد كتابتها (الراوتر أو فحص HTTP من مضاد الفيروسات يحذف فواصل السطور). يسترجع AirSlice السجلات الملتصقة تلقائيًا ويواصل إعادة المحاولة.${sampleLength ? ` طول البيانات غير المقروءة ${sampleLength} حرفًا.` : ''}${sample ? ` أول سطر غير مقروء (مقتطف): ${sample}` : ''}`,
            wireCutMidCut: (sent, got, want) => `مسح الهاتف ${want} عنصرًا وأرسل ${sent}، لكن ${got} فقط وصل — هناك شيء بين الهاتف والمتصفح يحذف وسط الاستجابة (الراوتر أو فحص HTTP من مضاد الفيروسات). يعيد AirSlice المحاولة تلقائيًا.`,
            parentFolder: 'المجلد السابق',
            todayLabel: 'اليوم',
            yesterdayLabel: 'أمس',
            directory: 'مجلد',
            folder: 'مجلد',
            emptyFolder: 'هذا المجلد فارغ',
            offlineBadge: 'غير متصل — تم قطع الاتصال',
            reconnectingBadge: 'إعادة الاتصال…',
            reconnectingNow: 'انقطع الاتصال — إعادة اتصال تلقائية. تبقى مكتبتك كما هي تمامًا.',
            offlineCached: 'غير متصل — عرض المجلد الذي تم تحميله مسبقًا',
            noMatchQuery: (q) => `لا توجد ملفات تطابق "${q}"`,
            scanningFolder: 'جارٍ قراءة محتوى المجلد…',
            sortName: 'الترتيب بالاسم',
            sortModified: 'الترتيب بتاريخ التعديل',
            sortAccessed: 'الترتيب بآخر فتح',
            sortSize: 'الترتيب بالحجم',
            selectAll: 'تحديد الكل',
            deselectAll: 'إلغاء تحديد الكل',
            itemsBadge: (n) => `${n} عناصر`,
            selectedBadge: (n) => `${n} محدد`,
            downloadSelectedZip: 'تحميل ZIP',
            clearSelection: 'إلغاء',
            view: 'عرض',
            downloadFile: 'تحميل الملف',
            confirmDownloadZipTitle: 'تحميل المجلد كملف ZIP؟',
            confirmDownloadZipPrompt: (name) => `تحميل <strong>"${name}"</strong>؟<br><br><div class="confirm-warning-box"><strong>أرشيف المجلد:</strong> سيتم تجميع كافة الملفات داخل هذا المجلد في ملف مضغوط ZIP واحد. قد يستغرق تحميل الملفات الكبيرة وقتاً.</div>`,
            cancel: 'إلغاء',
            downloadZipBtn: 'تحميل ZIP',
            preparingDownloadToast: 'جارٍ تحضير التحميل…',
            streamingZipToast: 'جارٍ ضغط وبث ملف ZIP… يرجى الانتظار.',
            streamingBatchToast: (n) => `جارٍ ضغط وبث ${n} عناصر كملف ZIP… يرجى الانتظار.`,
            uploadingFile: 'جارٍ رفع الملف…',
            startingUpload: 'بدء الرفع…',
            uploadComplete: 'تم الرفع بنجاح',
            uploadFailed: 'فشل الرفع',
            dropOverlayTitle: 'أفلت الملفات هنا للرفع',
            dropOverlaySubtitle: 'يتم نقل الملفات مباشرة إلى ذاكرة الهاتف بأقصى سرعة Wi-Fi',
            pinTitle: 'اقتران AirSlice',
            pinSubtitle: 'اطلب الموافقة بضغطة واحدة من الهاتف أو أدخل رمز PIN المكون من 4 أرقام.',
            requestApproval: 'طلب الموافقة بضغطة واحدة',
            sendingRequest: 'جارٍ إرسال الطلب…',
            waitingApproval: 'في انتظار الموافقة من الهاتف…',
            approved: 'تمت الموافقة على الاتصال',
            declined: 'تم رفض الاتصال من الهاتف',
            requestFailed: 'فشل الطلب',
            pinDivider: 'أو أدخل رمز PIN',
            submitPin: 'تأكيد الرمز',
            enter4DigitPin: 'يرجى إدخال رمز PIN المكون من 4 أرقام.',
            invalidPin: 'رمز PIN غير صحيح.',
            deviceBlocked: 'تم حظر هذا الجهاز من قبل المضيف. اطلب إلغاء الحظر ثم أعد تحديث الصفحة.',
            authenticating: 'جارٍ التحقق…',
            connectionError: (msg) => msg ? `خطأ في الاتصال: ${msg}` : 'خطأ في الاتصال',
            openTab: 'فتح في نافذة',
            filePreview: 'معاينة الملف',
            downloadBtnText: 'تنزيل',
            footerInfo: 'AirSlice • بث محلي مباشر',
            metaHeading: 'التفاصيل',
            metaName: 'الاسم',
            metaSize: 'الحجم',
            metaMime: 'النوع',
            metaModified: 'التعديل',
            metaPath: 'المسار',
            audioTrackStream: 'تشغيل المقطع الصوتي',
            openedAgo: (t) => `تم الفتح ${t}`,
            modifiedOn: (d) => `عُدّل ${d}`,
            justNow: 'الآن',
            minutesAgo: (m) => `منذ ${m} دقيقة`,
            hoursAgo: (h) => `منذ ${h} ساعة`,
            daysAgo: (d) => `منذ ${d} يوم`,
            recently: 'مؤخراً',
            folderLoadFailed: (msg) => `تعذر تحميل هذا المجلد: ${msg}`,
            folderLoadHint: 'تأكد من أن الخادم لا يزال يعمل على الهاتف ومن أنك متصل بنفس الشبكة، ثم أعد المحاولة.',
            retryLoad: 'إعادة المحاولة',
            sourceResolutionBadge: (w, h) => `المصدر ${w}×${h}`,
            codecUnsupportedWarning: (codecName) => `لا يستطيع هذا المتصفح فك ترميز فيديو ${codecName} — قد تبقى الصورة سوداء بينما يعمل الصوت. متصفح Edge أو Safari يدعمه، أو قم بتنزيل الملف للمشاهدة محلياً.`,
            playbackFailedWarning: 'فشل التشغيل في هذا المتصفح. ترميز الفيديو على الأرجح غير مدعوم — جرّب Edge أو Safari، أو قم بتنزيل الملف.',
            audioSwitchFailed: 'فشل تبديل المسار الصوتي — إعادة فتح الفيديو بالمسار المحدد…',
            audioTrackHint: (n) => `${n} مسارات صوتية — يتم التبديل بإعادة تحميل البث`,
            filterAll: 'الكل',
            filterVideos: 'فيديو',
            filterPhotos: 'صور',
            filterAudio: 'صوت',
            filterFolders: 'مجلدات',
            searchPlaceholderLong: 'ابحث عن الوسائط والملفات…',
            searchingLive: 'جارٍ البحث',
            searchInFolder: 'في شجرة هذا المجلد',
            searchNoMatches: (q) => `لا توجد نتائج تطابق "${q}" في شجرة هذا المجلد`,
            filterNoMatches: (label) => `لم يتم العثور على ${label} في شجرة هذا المجلد`,
            reconnectingAttempt: (n) => `انقطع الاتصال — جارٍ إعادة المحاولة تلقائياً (محاولة ${n})…`,
            refreshView: 'تحديث هذا العرض',
            searchingScope: 'البحث في',
            audioTracksLocked: (tracks) => `يحتوي هذا الملف على ${tracks} مسارات صوتية، لكن المتصفحات تعمل بالمسار الأول فقط هنا. ملفات MP4 تدعم التبديل، أو قم بتنزيل الملف لاختيار مسار محلياً.`,
            audioPill: 'الصوت',
            sortNameShort: 'الاسم',
            sortModifiedShort: 'التعديل',
            sortSizeShort: 'الحجم'
        }
    };

    let currentLang = 'en';
    let t = I18N.en;

    let currentPath = null;
    let currentFolderData = null;
    let currentFolderItems = [];
    let permissionLimitedFlag = false;
    // Live per-device send state, refreshed with every server-info poll so the
    // host's "May send files" switch reaches the guest within seconds.
    let hostUploadAllowed = true;
    // Signature of what the grid last painted: an identical revalidation
    // (heartbeat recovery, silent retry) skips the repaint so the view never
    // flickers or blanks while the connection heals.
    let lastPaintedFolderSig = null;
    // Consecutive completed streams whose done record promised more items than
    // actually arrived — the signature of a wire-level cut, never an empty phone.
    let wireCutStrikes = 0;
    let wireCutLast = null;
    // True once any listing/PIN/approval exchange succeeded this page load —
    // gates the lock button so an already-paired guest never sees the PIN
    // sheet again (it looked like a forced second PIN entry).
    let hasEverAuthenticated = false;
    let folderCacheReady = false;
    let currentImagesList = [];
    let currentImageIndex = -1;

    // Lightbox photo navigation: a tiny blob cache for the viewer's neighbors
    // (prev/current/next) so paging shows an already-loaded frame instead of
    // re-downloading through the no-cache /api/view endpoint, plus a token
    // that lets rapid arrow-key paging supersede stale transitions.
    const lbBlobCache = new Map();
    const LB_BLOB_MAX = 5;
    let lbNavToken = 0;

    function lbViewUrl(item) {
        return `/api/view?path=${encodeURIComponent(item.path)}`;
    }

    function lbStoreBlob(path, blob) {
        if (lbBlobCache.size >= LB_BLOB_MAX) {
            const oldestKey = lbBlobCache.keys().next().value;
            const oldest = lbBlobCache.get(oldestKey);
            if (oldest) URL.revokeObjectURL(oldest);
            lbBlobCache.delete(oldestKey);
        }
        lbBlobCache.set(path, URL.createObjectURL(blob));
    }

    function lbUrlFor(item) {
        return lbBlobCache.get(item.path) || lbViewUrl(item);
    }

    function lbPrefetch(item) {
        if (!item || lbBlobCache.has(item.path)) return;
        fetch(lbViewUrl(item))
            .then(r => r.ok ? r.blob() : Promise.reject(new Error('view unavailable')))
            .then(blob => lbStoreBlob(item.path, blob))
            .catch(() => { /* neighbors simply load on demand */ });
    }

    function lbReleaseBlobs() {
        for (const url of lbBlobCache.values()) URL.revokeObjectURL(url);
        lbBlobCache.clear();
    }
    let selectedItemsMap = new Map(); // path -> item
    let dragCounter = 0;
    let searchQuery = '';
    let currentMediaFilter = 'all';
    let pollingTimer = null;

    // Progressive streaming state (folder listings and recursive searches)
    let activeStreamController = null;
    let activeSearch = null; // { query, type } while a streamed search is on screen
    let searchDebounceTimer = null;
    let folderRetryAttempt = 0;
    let folderRetryTimer = null;
    let streamBuffer = [];
    let streamContext = null;
    let streamRenderTimer = null;

    let currentSortBy = localStorage.getItem('airslice_sort_by') || 'name';
    let currentSortDir = localStorage.getItem('airslice_sort_dir') || 'asc';
    let pendingZipAction = null; // Holds callback for confirmed ZIP download

    function applyLanguage(langTag) {
        currentLang = (langTag === 'ar') ? 'ar' : 'en';
        t = I18N[currentLang];

        const isRtl = (currentLang === 'ar');
        document.documentElement.lang = currentLang;
        document.documentElement.dir = isRtl ? 'rtl' : 'ltr';

        // Translate static navbar buttons and placeholders
        const btnUploadFile = document.getElementById('btn-upload-file');
        const btnZipCurrent = document.getElementById('btn-zip-current');
        const searchInput = document.getElementById('search-input');
        const btnToggleSelectAll = document.getElementById('btn-toggle-select-all');
        const btnBatchDownloadZip = document.getElementById('btn-batch-download-zip');
        const btnBatchClear = document.getElementById('btn-batch-clear');

        if (btnUploadFile) btnUploadFile.innerHTML = navIconSvg('upload') + `<span>${escapeHtml(t.upload)}</span>`;
        if (btnZipCurrent) {
            btnZipCurrent.innerHTML = navIconSvg('zip') + `<span class="dock-btn-label">${escapeHtml(t.downloadFolder)}</span>`;
            btnZipCurrent.title = t.downloadFolderTooltip;
        }
        if (searchInput) searchInput.placeholder = t.searchPlaceholderLong;

        document.querySelectorAll('#sort-segmented .sort-seg').forEach((seg) => {
            const key = { name: 'sortNameShort', modified: 'sortModifiedShort', size: 'sortSizeShort' }[seg.dataset.sort];
            if (key && t[key]) seg.textContent = t[key];
        });

        if (btnToggleSelectAll) {
            const isAllSelected = selectedItemsMap.size > 0 && selectedItemsMap.size === currentFolderItems.length;
            btnToggleSelectAll.innerText = isAllSelected ? t.deselectAll : t.selectAll;
        }
        if (btnBatchDownloadZip) btnBatchDownloadZip.innerText = t.downloadSelectedZip;
        if (btnBatchClear) btnBatchClear.innerText = t.clearSelection;

        // Translate filter pills
        document.querySelectorAll('#filter-pills .filter-pill').forEach((pill) => {
            const key = {
                all: 'filterAll',
                video: 'filterVideos',
                photo: 'filterPhotos',
                audio: 'filterAudio',
                folder: 'filterFolders'
            }[pill.dataset.filter];
            if (key && t[key]) pill.textContent = t[key];
        });

        // Translate modal texts if present
        const confirmTitle = document.getElementById('confirm-zip-title');
        const confirmCancelBtn = document.getElementById('btn-confirm-zip-cancel');
        const confirmProceedBtn = document.getElementById('btn-confirm-zip-proceed');
        if (confirmTitle) confirmTitle.innerText = t.confirmDownloadZipTitle;
        if (confirmCancelBtn) confirmCancelBtn.innerText = t.cancel;
        if (confirmProceedBtn) confirmProceedBtn.innerText = t.downloadZipBtn;

        // Translate Lightbox static elements if present
        const lbFooterInfo = document.getElementById('lb-footer-info');
        const lbMetaHeading = document.getElementById('lb-meta-heading');
        const lbLblName = document.getElementById('lb-lbl-name');
        const lbLblSize = document.getElementById('lb-lbl-size');
        const lbLblType = document.getElementById('lb-lbl-type');
        const lbLblDate = document.getElementById('lb-lbl-date');
        const lbLblPath = document.getElementById('lb-lbl-path');
        const lbBtnDownload = document.getElementById('lb-btn-download');

        if (lbFooterInfo) lbFooterInfo.innerText = t.footerInfo;
        if (lbMetaHeading) lbMetaHeading.innerText = t.metaHeading;
        if (lbLblName) lbLblName.innerText = t.metaName;
        if (lbLblSize) lbLblSize.innerText = t.metaSize;
        if (lbLblType) lbLblType.innerText = t.metaMime;
        if (lbLblDate) lbLblDate.innerText = t.metaModified;
        if (lbLblPath) lbLblPath.innerText = t.metaPath;
        if (lbBtnDownload) lbBtnDownload.innerText = t.downloadBtnText;

        // Translate login modal elements
        const loginModalTitle = document.getElementById('login-modal-title');
        const loginModalSubtitle = document.getElementById('login-modal-subtitle');
        const loginDividerText = document.getElementById('login-divider-text');
        const btnRequestApproval = document.getElementById('btn-request-approval');
        const approvalStatusText = document.getElementById('approval-status-text');
        const btnLogin = document.getElementById('btn-login');

        if (loginModalTitle) loginModalTitle.innerText = t.pinTitle;
        if (loginModalSubtitle) loginModalSubtitle.innerText = t.pinSubtitle;
        if (loginDividerText) loginDividerText.innerText = t.pinDivider;
        if (btnRequestApproval && !btnRequestApproval.disabled) btnRequestApproval.innerText = t.requestApproval;
        if (approvalStatusText && approvalStatusText.classList.contains('hidden')) {
            approvalStatusText.innerText = t.waitingApproval;
        }
        if (btnLogin) btnLogin.innerText = t.submitPin;

        // Translate drag overlay elements
        const dragTitle = document.getElementById('drag-overlay-title');
        const dragDesc = document.getElementById('drag-overlay-desc');
        if (dragTitle) dragTitle.innerText = t.dropOverlayTitle;
        if (dragDesc) dragDesc.innerText = t.dropOverlaySubtitle;

    }


    // ---------------------------------------------------------------------
    // Live Camera (browser guest)
    //
    // Consumes the phone's MJPEG endpoint from the camera's analysis
    // surface. One viewer at a time; the phone refuses while a desktop
    // streams, and the desktop is refused while this viewer is open. The
    // stream ends when the image is removed from the DOM (socket close).
    // ---------------------------------------------------------------------

    const cameraState = {
        open: false,
        streamUrl: '',
        infoTimer: null,
        mirror: false,
        facing: 'front',
    };

    function applyCameraAvailability(data) {
        const btn = document.getElementById('btn-live-camera');
        if (!btn) return;
        const available = !!(data && data.cameraAvailable);
        btn.classList.toggle('hidden', !available);
        btn.classList.toggle('live', available && cameraState.open);
    }

    function cameraSetMessage(title, hint, retryable) {
        const box = document.getElementById('camera-message');
        const titleEl = document.getElementById('camera-message-title');
        const hintEl = document.getElementById('camera-message-hint');
        const retry = document.getElementById('camera-retry');
        if (!box) return;
        if (!title) {
            box.classList.add('hidden');
            return;
        }
        titleEl.textContent = title;
        hintEl.textContent = hint || '';
        retry.classList.toggle('hidden', !retryable);
        box.classList.remove('hidden');
    }

    async function cameraRefreshInfo() {
        try {
            const res = await fetch('/api/camera/info');
            if (!res.ok) return;
            const info = await res.json();
            const statusText = document.getElementById('camera-status-text');
            const dot = document.getElementById('camera-live-dot');
            if (statusText && info.active) {
                cameraState.facing = info.camera || cameraState.facing;
                statusText.textContent = `${info.deviceName || 'Phone'} · ${cameraState.facing === 'front' ? t.cameraFront : t.cameraBack} · ${info.streamToGuest ? (info.guestMirror ? 'LIVE · mirrored' : 'LIVE') : t.cameraStarting}`;
            }
            if (dot) dot.classList.toggle('live', !!(info.active && info.streamToGuest));
            const switchBtn = document.getElementById('camera-switch');
            if (switchBtn && info.active) {
                switchBtn.textContent = cameraState.facing === 'front' ? t.cameraUseBack : t.cameraUseFront;
                switchBtn.classList.toggle('hidden', !Array.isArray(info.cameras) || info.cameras.length < 2);
            }
            const torchBtn = document.getElementById('camera-torch');
            if (torchBtn && info.active) {
                torchBtn.classList.toggle('hidden', !info.torchAvailable);
                torchBtn.textContent = `${t.cameraTorch}${info.torch ? ' ✓' : ''}`;
                cameraState.torch = !!info.torch;
            }
            if (!info.active && cameraState.open) {
                cameraSetMessage(t.cameraStoppedTitle, t.cameraOffHint, false);
                stopCameraViewer(true);
            }
        } catch (err) {
            // Transient poll failure: the stream itself reports disconnects.
        }
    }

    function startCameraViewer() {
        if (cameraState.open) return;
        const overlay = document.getElementById('camera-overlay');
        const frame = document.getElementById('camera-frame');
        if (!overlay || !frame) return;
        cameraState.open = true;
        cameraState.mirror = false;
        cameraState.streamUrl = '/api/camera/stream';
        overlay.classList.remove('hidden');
        cameraSetMessage(t.cameraConnecting, t.cameraConnectingHint, false);
        // A cache-busting query keeps reused viewers from showing a stale
        // frame; the browser reads until the socket closes.
        frame.src = `${cameraState.streamUrl}?t=${Date.now()}`;
        frame.onerror = () => {
            if (!cameraState.open) return;
            cameraSetMessage(t.cameraDisconnectedTitle, t.cameraDisconnectedHint, true);
        };
        frame.onload = () => {
            // The MJPEG part arrived: real frames are flowing.
            cameraSetMessage(null);
        };
        document.getElementById('camera-status-text').textContent = t.cameraStarting;
        cameraState.infoTimer = setInterval(cameraRefreshInfo, 2000);
        cameraRefreshInfo();
        applyCameraAvailability({ cameraAvailable: true });
    }

    function stopCameraViewer(keepMessage) {
        const overlay = document.getElementById('camera-overlay');
        const frame = document.getElementById('camera-frame');
        cameraState.open = false;
        if (cameraState.infoTimer) {
            clearInterval(cameraState.infoTimer);
            cameraState.infoTimer = null;
        }
        if (frame) {
            frame.onerror = null;
            frame.onload = null;
            frame.src = '';
        }
        if (overlay) overlay.classList.add('hidden');
        if (!keepMessage) cameraSetMessage(null);
        applyCameraAvailability({ cameraAvailable: true });
    }

    function initCameraViewer() {
        const btn = document.getElementById('btn-live-camera');
        if (!btn) return;
        btn.addEventListener('click', () => {
            if (cameraState.open) {
                stopCameraViewer(false);
            } else {
                startCameraViewer();
            }
        });
        document.getElementById('camera-close').addEventListener('click', () => stopCameraViewer(false));
        document.getElementById('camera-retry').addEventListener('click', () => {
            cameraSetMessage(null);
            const frame = document.getElementById('camera-frame');
            frame.src = `${cameraState.streamUrl}?t=${Date.now()}`;
        });
        document.getElementById('camera-mirror').addEventListener('click', async () => {
            cameraState.mirror = !cameraState.mirror;
            document.getElementById('camera-mirror').textContent = cameraState.mirror ? `${t.cameraMirror} ✓` : t.cameraMirror;
            try {
                await fetch(`/api/camera/guest-mirror?mirror=${cameraState.mirror}`, { method: 'POST' });
            } catch (err) { /* status poll reflects reality */ }
        });
        document.getElementById('camera-fit').addEventListener('click', () => {
            const frame = document.getElementById('camera-frame');
            const fill = frame.classList.toggle('camera-frame-fill');
            document.getElementById('camera-fit').textContent = fill ? t.cameraFit : t.cameraFill;
        });
        document.getElementById('camera-switch').addEventListener('click', async () => {
            try {
                await fetch('/api/camera/switch', { method: 'POST' });
                cameraRefreshInfo();
            } catch (err) { /* status poll reflects reality */ }
        });
        document.getElementById('camera-torch').addEventListener('click', async () => {
            const next = !cameraState.torch;
            try {
                await fetch(`/api/camera/torch?on=${next}`, { method: 'POST' });
                cameraRefreshInfo();
            } catch (err) { /* status poll reflects reality */ }
        });
    }

    document.addEventListener('DOMContentLoaded', () => {
        initEventListeners();
        initCameraViewer();
        initHistoryNavigation();
        initSortControls();
        initLightbox();
        initDragAndDrop();
        initConfirmZipModal();
        startHeartbeat();
        loadInitialData();
    });

    function initEventListeners() {
        const btnLogin = document.getElementById('btn-login');
        const btnRequestApproval = document.getElementById('btn-request-approval');
        const pinInput = document.getElementById('pin-input');
        const btnZipCurrent = document.getElementById('btn-zip-current');
        const btnUploadFile = document.getElementById('btn-upload-file');

        // Header lock button: opens the pairing sheet (prototype top-right button).
        // When the guest is ALREADY paired this must not reopen the PIN sheet —
        // reopening it looked like the server was demanding a second PIN.
        const btnPairing = document.getElementById('btn-pairing');
        if (btnPairing) {
            btnPairing.addEventListener('click', () => {
                const loginModal = document.getElementById('login-modal');
                if (hasEverAuthenticated) {
                    showInfoToast(t.alreadyPaired(serverInfoDeviceName()), 3000);
                    return;
                }
                if (loginModal) loginModal.classList.remove('hidden');
            });
        }

        // Pairing sheet dismissal: X button, overlay click and Esc — the sheet
        // previously trapped the guest once opened from the lock button.
        const btnPairingClose = document.getElementById('btn-pairing-close');
        if (btnPairingClose) {
            btnPairingClose.addEventListener('click', closePairingModal);
        }
        const loginModalOverlay = document.getElementById('login-modal');
        if (loginModalOverlay) {
            loginModalOverlay.addEventListener('click', (e) => {
                if (e.target === loginModalOverlay) closePairingModal();
            });
        }
        document.addEventListener('keydown', (e) => {
            if (e.key === 'Escape') {
                const modal = document.getElementById('login-modal');
                if (modal && !modal.classList.contains('hidden')) closePairingModal();
            }
        });

        // Spotlight shortcut: Ctrl/Cmd+K focuses the filter capsule
        document.addEventListener('keydown', (e) => {
            if ((e.metaKey || e.ctrlKey) && (e.key === 'k' || e.key === 'K')) {
                e.preventDefault();
                const searchEl = document.getElementById('search-input');
                if (searchEl) searchEl.focus();
            }
        });
        const filePicker = document.getElementById('file-picker');
        const searchInput = document.getElementById('search-input');
        const btnToggleSelectAll = document.getElementById('btn-toggle-select-all');
        const btnBatchDownloadZip = document.getElementById('btn-batch-download-zip');
        const btnBatchClear = document.getElementById('btn-batch-clear');
        const btnNavBack = document.getElementById('btn-nav-back');

        if (btnNavBack) {
            btnNavBack.addEventListener('click', () => {
                // If history state exists and isn't root, use browser history.back()
                if (window.history.length > 1 && window.history.state && !window.history.state.isRoot) {
                    window.history.back();
                } else if (currentFolderData && currentFolderData.parentPath) {
                    loadFolder(currentFolderData.parentPath);
                }
            });
        }

        if (btnLogin) {
            btnLogin.addEventListener('click', handlePinLogin);
        }

        if (btnRequestApproval) {
            btnRequestApproval.addEventListener('click', handleRequestApproval);
        }

        if (pinInput) {
            pinInput.addEventListener('keypress', (e) => {
                if (e.key === 'Enter') handlePinLogin();
            });
        }

        if (btnUploadFile && filePicker) {
            btnUploadFile.addEventListener('click', () => {
                if (!hostUploadAllowed) {
                    showInfoToast(t.uploadsBlockedByHost, 4000);
                    return;
                }
                filePicker.click();
            });

            filePicker.addEventListener('change', (e) => {
                if (e.target.files && e.target.files.length > 0) {
                    handleFilesUploadQueue(e.target.files);
                    filePicker.value = '';
                }
            });
        }

        if (btnZipCurrent) {
            btnZipCurrent.addEventListener('click', (e) => {
                e.preventDefault();
                const folderName = (currentFolderData && currentFolderData.currentPath)
                    ? (currentFolderData.currentPath.split('/').filter(Boolean).pop() || t.storageHome)
                    : t.storageHome;
                showConfirmZipModal(folderName, () => {
                    triggerZipDownload(currentPath);
                });
            });
        }

        if (btnToggleSelectAll) {
            btnToggleSelectAll.addEventListener('click', handleToggleSelectAll);
        }

        if (btnBatchDownloadZip) {
            btnBatchDownloadZip.addEventListener('click', handleBatchZipDownload);
        }

        if (btnBatchClear) {
            btnBatchClear.addEventListener('click', clearAllSelections);
        }

        document.querySelectorAll('#filter-pills .filter-pill').forEach((pill) => {
            pill.addEventListener('click', () => {
                setFilterPill(pill.dataset.filter || 'all');
                handleSearchIntent();
            });
        });

        document.querySelectorAll('#filter-pills .filter-pill').forEach((pill) => {
            pill.addEventListener('click', () => {
                setFilterPill(pill.dataset.filter || 'all');
                handleSearchIntent();
            });
        });

        document.querySelectorAll('#filter-pills .filter-pill').forEach((pill) => {
            pill.addEventListener('click', () => {
                setFilterPill(pill.dataset.filter || 'all');
                handleSearchIntent();
            });
        });

        document.querySelectorAll('#filter-pills .filter-pill').forEach((pill) => {
            pill.addEventListener('click', () => {
                setFilterPill(pill.dataset.filter || 'all');
                handleSearchIntent();
            });
        });

        if (searchInput) {
            searchInput.addEventListener('input', (e) => {
                searchQuery = (e.target.value || '').trim();
                const clearBtn = document.getElementById('search-clear');
                if (clearBtn) clearBtn.classList.toggle('hidden', searchQuery.length === 0);

                if (searchDebounceTimer) clearTimeout(searchDebounceTimer);
                searchDebounceTimer = setTimeout(() => {
                    handleSearchIntent();
                }, 350);
            });
        }

        const searchClear = document.getElementById('search-clear');
        if (searchClear) {
            searchClear.addEventListener('click', () => {
                const input = document.getElementById('search-input');
                if (input) input.value = '';
                searchQuery = '';
                searchClear.classList.add('hidden');
                if (searchDebounceTimer) clearTimeout(searchDebounceTimer);
                handleSearchIntent();
            });
        }

        const btnRefresh = document.getElementById('btn-refresh');
        if (btnRefresh) {
            btnRefresh.addEventListener('click', () => {
                refreshCurrentView();
            });
        }
    }

    /**
     * Decides what the current search box + filter pill combination should show:
     * video/photo/audio pills always stream a recursive type search, a typed query
     * streams a recursive name search, and everything else shows the plain folder.
     */
    function handleSearchIntent() {
        const typeSearchActive = ['video', 'photo', 'audio'].includes(currentMediaFilter);

        if (searchQuery) {
            startStreamedSearch({ query: searchQuery, type: typeSearchActive ? currentMediaFilter : null });
        } else if (typeSearchActive) {
            startStreamedSearch({ query: null, type: currentMediaFilter });
        } else if (activeSearch) {
            activeSearch = null;
            loadFolder(currentPath);
        } else if (currentFolderData) {
            renderGrid();
        }
    }

    function initHistoryNavigation() {
        window.addEventListener('popstate', (e) => {
            const confirmModal = document.getElementById('confirm-zip-modal');
            const lightboxModal = document.getElementById('lightbox-modal');

            let modalDismissed = false;

            // If Confirm ZIP modal is open, back gesture dismisses the modal
            if (confirmModal && !confirmModal.classList.contains('hidden')) {
                confirmModal.classList.add('hidden');
                pendingZipAction = null;
                modalDismissed = true;
            }

            // If Lightbox preview modal is open, back gesture closes preview
            if (lightboxModal && !lightboxModal.classList.contains('hidden')) {
                closeLightboxModal(true); // true = popstate already occurred
                modalDismissed = true;
            }

            // If a modal was dismissed, stop here so user stays in their current folder
            if (modalDismissed) {
                return;
            }

            // Normal folder navigation on back/forward
            const targetPath = (e.state && e.state.folderPath) ? e.state.folderPath : null;
            loadFolder(targetPath, false); // false = don't push state again
        });
    }

    function initConfirmZipModal() {
        const modal = document.getElementById('confirm-zip-modal');
        const btnCancel = document.getElementById('btn-confirm-zip-cancel');
        const btnProceed = document.getElementById('btn-confirm-zip-proceed');

        function dismissModal() {
            if (modal) modal.classList.add('hidden');
            pendingZipAction = null;
            if (window.history.state && window.history.state.isModal) {
                window.history.back();
            }
        }

        if (btnCancel) {
            btnCancel.addEventListener('click', dismissModal);
        }

        if (btnProceed) {
            btnProceed.addEventListener('click', () => {
                const action = pendingZipAction;
                if (modal) modal.classList.add('hidden');
                pendingZipAction = null;
                if (window.history.state && window.history.state.isModal) {
                    window.history.back();
                }
                if (typeof action === 'function') {
                    action();
                }
            });
        }

        if (modal) {
            modal.addEventListener('click', (e) => {
                if (e.target === modal) {
                    dismissModal();
                }
            });
        }
    }

    function showConfirmZipModal(targetName, onProceed) {
        const modal = document.getElementById('confirm-zip-modal');
        const title = document.getElementById('confirm-zip-title');
        const desc = document.getElementById('confirm-zip-desc');
        const confirmCancelBtn = document.getElementById('btn-confirm-zip-cancel');
        const confirmProceedBtn = document.getElementById('btn-confirm-zip-proceed');

        if (!modal) {
            if (typeof onProceed === 'function') onProceed();
            return;
        }

        pendingZipAction = onProceed;
        if (title) {
            title.innerText = t.confirmDownloadZipTitle;
        }
        if (desc) {
            desc.innerHTML = t.confirmDownloadZipPrompt(escapeHtml(targetName));
        }
        if (confirmCancelBtn) {
            confirmCancelBtn.innerText = t.cancel;
        }
        if (confirmProceedBtn) {
            confirmProceedBtn.innerText = t.downloadZipBtn;
        }
        modal.classList.remove('hidden');

        // Push modal state so mobile Android back button dismisses modal instead of exiting
        if (!window.history.state || !window.history.state.isModal) {
            window.history.pushState({ folderPath: currentPath, isModal: true, modalType: 'confirm-zip' }, '', window.location.href);
        }
    }

    function initSortControls() {
        const btnSortDir = document.getElementById('btn-sort-direction');
        const segments = document.querySelectorAll('#sort-segmented .sort-seg');

        // Sort choices stored by older builds may no longer exist as segments
        if (!['name', 'modified', 'size'].includes(currentSortBy)) {
            currentSortBy = 'name';
            localStorage.setItem('airslice_sort_by', currentSortBy);
        }

        segments.forEach((seg) => {
            seg.classList.toggle('active', seg.dataset.sort === currentSortBy);
            seg.addEventListener('click', () => {
                currentSortBy = seg.dataset.sort || 'name';
                localStorage.setItem('airslice_sort_by', currentSortBy);
                segments.forEach((s) => s.classList.toggle('active', s === seg));
                renderGrid();
            });
        });

        if (btnSortDir) {
            btnSortDir.innerText = currentSortDir === 'asc' ? '\u2191' : '\u2193';
            btnSortDir.addEventListener('click', () => {
                currentSortDir = currentSortDir === 'asc' ? 'desc' : 'asc';
                localStorage.setItem('airslice_sort_dir', currentSortDir);
                btnSortDir.innerText = currentSortDir === 'asc' ? '\u2191' : '\u2193';
                renderGrid();
            });
        }
    }

    function getSortedItems(items) {
        if (!items || items.length === 0) return [];

        const dirMult = currentSortDir === 'asc' ? 1 : -1;

        return [...items].sort((a, b) => {
            if (!a && !b) return 0;
            if (!a) return 1;
            if (!b) return -1;

            // Rule 1: Always keep Directories first at top
            if (a.isDirectory && !b.isDirectory) return -1;
            if (!a.isDirectory && b.isDirectory) return 1;

            // Rule 2: Sort among same type (both directories or both files)
            let comp = 0;
            if (currentSortBy === 'name') {
                comp = (a.name || '').localeCompare(b.name || '', undefined, { numeric: true, sensitivity: 'base' });
            } else if (currentSortBy === 'modified') {
                comp = (a.lastModified || 0) - (b.lastModified || 0);
            } else if (currentSortBy === 'accessed') {
                const aTime = (a.lastAccessedMillis || a.lastModified) || 0;
                const bTime = (b.lastAccessedMillis || b.lastModified) || 0;
                comp = aTime - bTime;
            } else if (currentSortBy === 'size') {
                comp = (a.sizeBytes || 0) - (b.sizeBytes || 0);
            }

            return comp * dirMult;
        });
    }

    function getRelativeTimeString(epochMs) {
        if (!epochMs || epochMs <= 0) return t.recently;
        const now = Date.now();
        const diffSec = Math.floor((now - epochMs) / 1000);

        if (diffSec < 60) return t.justNow;
        const diffMin = Math.floor(diffSec / 60);
        if (diffMin < 60) return t.minutesAgo(diffMin);
        const diffHours = Math.floor(diffMin / 60);
        if (diffHours < 24) return t.hoursAgo(diffHours);
        const diffDays = Math.floor(diffHours / 24);
        if (diffDays < 30) return t.daysAgo(diffDays);

        const d = new Date(epochMs);
        return d.toLocaleDateString(currentLang === 'ar' ? 'ar' : 'en');
    }

    function isMediaFileName(name, mimeType) {
        if (!name) return false;
        const lowerName = name.toLowerCase();
        const lowerMime = (mimeType || '').toLowerCase();

        if (lowerMime.startsWith('image/') || lowerMime.startsWith('video/')) return true;

        const mediaExts = [
            '.jpg', '.jpeg', '.png', '.webp', '.gif', '.bmp', '.heic', '.heif',
            '.svg', '.ico', '.tiff', '.tif', '.dng',
            '.mp4', '.mkv', '.avi', '.mov', '.webm', '.3gp', '.ts', '.m4v'
        ];

        return mediaExts.some(ext => lowerName.endsWith(ext));
    }

    function handleToggleSelectAll() {
        if (!currentFolderItems || currentFolderItems.length === 0) return;

        if (selectedItemsMap.size === currentFolderItems.length) {
            clearAllSelections();
        } else {
            selectedItemsMap.clear();
            currentFolderItems.forEach(item => {
                selectedItemsMap.set(item.path, item);
            });
            updateBatchBar();
            if (currentFolderData) {
                renderGrid(currentFolderData);
            }
        }
    }

    function clearAllSelections() {
        selectedItemsMap.clear();
        updateBatchBar();
        if (currentFolderData) {
            renderGrid(currentFolderData);
        }
    }

    function updateBatchBar() {
        const batchBar = document.getElementById('batch-bar');
        const batchCount = document.getElementById('batch-count');
        const batchSize = document.getElementById('batch-size');
        const btnToggleSelectAll = document.getElementById('btn-toggle-select-all');
        const grid = document.getElementById('grid');

        const selectedCount = selectedItemsMap.size;

        document.body.classList.toggle('selection-active', selectedCount > 0);

        if (selectedCount === 0) {
            if (batchBar) batchBar.classList.add('hidden');
            if (grid) grid.classList.remove('has-selection');
            if (btnToggleSelectAll) btnToggleSelectAll.innerText = t.selectAll;
            return;
        }

        if (batchBar) batchBar.classList.remove('hidden');
        if (grid) grid.classList.add('has-selection');

        if (btnToggleSelectAll) {
            if (selectedCount === currentFolderItems.length && currentFolderItems.length > 0) {
                btnToggleSelectAll.innerText = t.deselectAll;
            } else {
                btnToggleSelectAll.innerText = t.selectAll;
            }
        }

        let totalBytes = 0;
        selectedItemsMap.forEach((item) => {
            totalBytes += (item.sizeBytes || 0);
        });

        if (batchCount) batchCount.innerText = t.selectedBadge(selectedCount);
        if (batchSize) batchSize.innerText = `(${formatBytes(totalBytes)})`;
    }

    function handleBatchZipDownload() {
        if (selectedItemsMap.size === 0) return;

        const count = selectedItemsMap.size;
        showConfirmZipModal(t.selectedBadge(count), () => {
            const paths = Array.from(selectedItemsMap.keys());
            const pathsParam = paths.map(p => 'paths=' + encodeURIComponent(p)).join('&');
            const url = `/download-zip?${pathsParam}`;

            showInfoToast(t.streamingBatchToast(count), 4000);

            const anchor = document.createElement('a');
            anchor.href = url;
            anchor.setAttribute('download', '');
            document.body.appendChild(anchor);
            anchor.click();
            document.body.removeChild(anchor);
        });
    }

    let serverRequirePin = true;
    let lastKnownDeviceName = '';

    function serverInfoDeviceName() {
        return lastKnownDeviceName || (currentFolderData && currentFolderData.deviceName) || 'AirSlice';
    }

    function closePairingModal() {
        const modal = document.getElementById('login-modal');
        if (modal) modal.classList.add('hidden');
        // Stop any in-flight one-tap approval poll so the button resets cleanly
        if (pollingTimer) { clearInterval(pollingTimer); pollingTimer = null; }
        const statusText = document.getElementById('approval-status-text');
        if (statusText) statusText.classList.add('hidden');
    }

    /** Pushes the host's per-device send state into the dock: the Upload
     *  button visibly disables and any attempted send (button, drag-drop)
     *  explains why up front instead of failing after the fact. Polled with
     *  the heartbeat, so a flip on the phone lands here within seconds. */
    function applyUploadState(data) {
        if (!data || typeof data !== 'object') return;
        if (typeof data.uploadAllowed === 'boolean') hostUploadAllowed = data.uploadAllowed;
        const btn = document.getElementById('btn-upload-file');
        if (btn) {
            btn.classList.toggle('dock-btn-disabled', !hostUploadAllowed);
            btn.title = hostUploadAllowed ? '' : t.uploadsBlockedByHost;
        }
    }

    async function loadServerInfo() {
        const connBadge = document.getElementById('conn-badge');

        try {
            const res = await fetch('/api/server-info');
            if (res.ok) {
                const data = await res.json();
                serverRequirePin = !!data.requirePin;
                if (data.deviceName) lastKnownDeviceName = data.deviceName;
                applyUploadState(data);
                applyCameraAvailability(data);

                // Apply language and text direction from server/app preference
                if (data.language) {
                    applyLanguage(data.language);
                }

                if (connBadge) {
                    const connText = connBadge.querySelector('.conn-text') || connBadge;
                    // Color = connection STATUS (green while healthy); the text
                    // still names the transport so users know how they connect.
                    connBadge.className = 'connection-badge connection-connected';
                    if (data.connectionMode === 'HOTSPOT_DIRECT') {
                        connText.textContent = t.hotspotTurbo;
                    } else if (data.connectionMode === 'USB_TETHERING') {
                        connText.textContent = t.usbTethering;
                    } else {
                        connText.textContent = t.wifiRouter;
                    }
                }
            }
        } catch (err) {
            console.log('Failed to fetch server info:', err);
        }
    }

    async function handleRequestApproval() {
        const btn = document.getElementById('btn-request-approval');
        const statusText = document.getElementById('approval-status-text');
        const errorText = document.getElementById('login-error');

        if (btn) {
            btn.disabled = true;
            btn.innerText = t.sendingRequest;
        }

        if (errorText) errorText.innerText = '';
        if (statusText) {
            statusText.innerText = t.waitingApproval;
            statusText.classList.remove('hidden');
        }

        try {
            const res = await fetch('/auth/request-approval', { method: 'POST' });
            if (res.ok) {
                const data = await res.json();
                if (data.success && data.requestId) {
                    pollApprovalStatus(data.requestId);
                } else {
                    resetApprovalButton(t.requestFailed);
                }
            } else {
                resetApprovalButton(t.requestFailed);
            }
        } catch (err) {
            resetApprovalButton(t.connectionError(err.message));
        }
    }

    function pollApprovalStatus(requestId) {
        if (pollingTimer) clearInterval(pollingTimer);

        pollingTimer = setInterval(async () => {
            try {
                const res = await fetch(`/auth/check-approval?requestId=${encodeURIComponent(requestId)}`);
                // A structured rejection (DEVICE_LIMIT above all) ends the poll
                // with the server's own explanation instead of polling forever.
                if (!res.ok) {
                    let reason = '';
                    try {
                        const body = await res.json();
                        reason = (body && body.error && !/HTTP/i.test(body.error)) ? body.error : '';
                    } catch (_) { /* non-JSON rejection */ }
                    clearInterval(pollingTimer);
                    pollingTimer = null;
                    resetApprovalButton(reason || t.declined);
                    return;
                }
                const data = await res.json();
                const statusText = document.getElementById('approval-status-text');

                if (data.status === 'APPROVED') {
                    clearInterval(pollingTimer);
                    pollingTimer = null;
                    hasEverAuthenticated = true;

                    if (statusText) statusText.innerText = t.approved;

                    setTimeout(async () => {
                        const modal = document.getElementById('login-modal');
                        if (modal) modal.classList.add('hidden');

                        await loadServerInfo();
                        await loadStorageStats();
                        await loadFolder(currentPath);
                    }, 500);

                } else if (data.status === 'DENIED') {
                    clearInterval(pollingTimer);
                    pollingTimer = null;
                    resetApprovalButton(t.declined);
                }
            } catch (err) {
                console.log('Poll error:', err);
            }
        }, 1000);
    }

    function resetApprovalButton(message) {
        const btn = document.getElementById('btn-request-approval');
        const statusText = document.getElementById('approval-status-text');

        if (btn) {
            btn.disabled = false;
            btn.innerText = t.requestApproval;
        }

        if (statusText && message) {
            statusText.innerText = message;
            statusText.classList.remove('hidden');
        }
    }

    function initLightbox() {
        const lightboxModal = document.getElementById('lightbox-modal');
        const btnClose = document.getElementById('lb-btn-close');
        const btnPrevImg = document.getElementById('lb-btn-prev-img');
        const btnNextImg = document.getElementById('lb-btn-next-img');

        if (btnClose) {
            btnClose.addEventListener('click', () => closeLightboxModal());
        }

        if (btnPrevImg) {
            btnPrevImg.addEventListener('click', (e) => {
                e.stopPropagation();
                showPreviousImage();
            });
        }

        if (btnNextImg) {
            btnNextImg.addEventListener('click', (e) => {
                e.stopPropagation();
                showNextImage();
            });
        }

        if (lightboxModal) {
            lightboxModal.addEventListener('click', (e) => {
                if (e.target === lightboxModal) {
                    closeLightboxModal();
                }
            });
        }

        window.addEventListener('keydown', (e) => {
            const lightboxModal = document.getElementById('lightbox-modal');
            if (!lightboxModal || lightboxModal.classList.contains('hidden')) return;

            if (e.key === 'Escape') {
                closeLightboxModal();
            } else if (e.key === 'ArrowLeft') {
                showPreviousImage();
            } else if (e.key === 'ArrowRight') {
                showNextImage();
            }
        });
    }

    function showNextImage() {
        navigateLightboxImage(1);
    }

    function showPreviousImage() {
        navigateLightboxImage(-1);
    }

    /**
     * Directional photo navigation: the current frame slides out toward the
     * movement direction, the target frame slides in from the opposite edge,
     * and neighbors are preloaded as blobs so repeated paging feels instant.
     * The token makes rapid arrow-key paging supersede stale animations
     * instead of queueing them. prefers-reduced-motion flattens both phases
     * through the global reduced-motion rule.
     */
    function navigateLightboxImage(direction) {
        if (currentImagesList.length <= 1 || currentImageIndex < 0) return;
        const nextIndex = (currentImageIndex + direction + currentImagesList.length) % currentImagesList.length;
        const target = currentImagesList[nextIndex];
        const imagePlayer = document.getElementById('lb-image-player');
        if (!imagePlayer || !target) return;

        const token = ++lbNavToken;
        const apply = () => {
            if (token !== lbNavToken) return; // superseded by a newer navigation
            applyViewerImage(target, nextIndex, direction, token);
        };
        if (lbBlobCache.has(target.path)) {
            apply();
        } else {
            fetch(lbViewUrl(target))
                .then(r => r.ok ? r.blob() : Promise.reject(new Error('view unavailable')))
                .then(blob => { lbStoreBlob(target.path, blob); apply(); })
                .catch(() => apply());
        }
    }

    /** Swaps the viewer to [item] at [index], animating the direction of travel. */
    function applyViewerImage(item, index, direction, token) {
        const imagePlayer = document.getElementById('lb-image-player');
        const lbTitle = document.getElementById('lb-title');
        const lbImgCounter = document.getElementById('lb-img-counter');
        if (!imagePlayer) return;

        currentImageIndex = index;
        if (lbTitle) lbTitle.innerText = item.name;
        if (lbImgCounter) lbImgCounter.innerText = `${index + 1} / ${currentImagesList.length}`;

        // Phase 1: slide the old frame out toward the travel direction.
        imagePlayer.classList.remove('lb-img-enter-left', 'lb-img-enter-right', 'lb-img-leave-left', 'lb-img-leave-right');
        void imagePlayer.offsetWidth;
        imagePlayer.classList.add(direction > 0 ? 'lb-img-leave-left' : 'lb-img-leave-right');

        setTimeout(() => {
            // A navigation fired mid-animation supersedes this swap; the newer
            // call already reset the classes and its own timeout takes over.
            if (token !== lbNavToken) return;
            // Phase 2: swap the source and slide the new frame in.
            imagePlayer.classList.remove('lb-img-leave-left', 'lb-img-leave-right');
            imagePlayer.src = lbUrlFor(item);
            void imagePlayer.offsetWidth;
            imagePlayer.classList.add(direction > 0 ? 'lb-img-enter-right' : 'lb-img-enter-left');
            // Warm the next neighbors so subsequent paging needs no network wait.
            lbPrefetch(currentImagesList[(index + 1) % currentImagesList.length]);
            lbPrefetch(currentImagesList[(index - 1 + currentImagesList.length) % currentImagesList.length]);
        }, 160);
    }

    // ==============================
    // ArtPlayer (MX-style) video engine
    // ==============================

    let artPlayerInstance = null;

    function destroyArtPlayer() {
        if (artPlayerInstance) {
            // Pause the underlying element first: ArtPlayer.destroy() can throw
            // mid-teardown (e.g. while the decoder is still warming up), which
            // would otherwise leave a hidden element playing audio after close.
            try {
                if (artPlayerInstance.video) artPlayerInstance.video.pause();
            } catch (err) {
                console.log('Video pause before destroy failed:', err);
            }
            try {
                artPlayerInstance.destroy(false);
            } catch (err) {
                console.log('ArtPlayer destroy failed:', err);
            }
            artPlayerInstance = null;
        }

        // Last line of defense: no media element survives a close, ever.
        const artContainer = document.getElementById('lb-artplayer-container');
        if (artContainer) {
            artContainer.querySelectorAll('video, audio').forEach((el) => {
                try { el.pause(); } catch (err) { /* already stopped */ }
                try { el.removeAttribute('src'); el.load(); } catch (err) { /* already cleared */ }
            });
            artContainer.innerHTML = '';
        }
    }

    // Sidecar subtitles (SRT/ASS/SSA/VTT) sharing the video's base name in the
    // same folder. Matching tolerates language/edition tags: "movie.en.srt",
    // "movie-en", "movie_forced" all pair with "movie.mp4".
    const SUBTITLE_EXTENSIONS = ['srt', 'vtt', 'ass', 'ssa'];

    function subtitleTagOf(videoName, subtitleName) {
        const videoStem = String(videoName).replace(/\.[^.]+$/, '').toLowerCase();
        const subtitleStem = String(subtitleName).replace(/\.[^.]+$/, '').toLowerCase();
        if (!videoStem || !subtitleStem) return null;
        if (subtitleStem === videoStem) return '';
        for (const sep of ['.', '-', '_']) {
            const prefix = videoStem + sep;
            if (subtitleStem.startsWith(prefix)) {
                const tag = subtitleStem.slice(prefix.length);
                if (/^[a-z]{2,3}$/.test(tag) ||
                    ['forced', 'full', 'sdh', 'cc', 'default', 'english', 'original'].includes(tag)) {
                    return tag;
                }
            }
        }
        return null;
    }

    function subtitleTypeFor(ext) {
        // ArtPlayer natively parses srt/ass into WebVTT; .ssa shares the same
        // dialogue format so it rides the ass parser
        return ext === 'ssa' ? 'ass' : ext;
    }

    function findSidecarSubtitles(videoItem) {
        const matches = [];
        for (const f of currentFolderItems) {
            if (f.isDirectory) continue;
            const extMatch = f.name.match(/\.([a-z0-9]+)$/i);
            if (!extMatch) continue;
            const ext = extMatch[1].toLowerCase();
            if (!SUBTITLE_EXTENSIONS.includes(ext)) continue;
            const tag = subtitleTagOf(videoItem.name, f.name);
            if (tag === null) continue;
            matches.push({
                url: `/api/view?path=${encodeURIComponent(f.path)}`,
                name: tag === '' ? f.name : tag.charAt(0).toUpperCase() + tag.slice(1),
                type: subtitleTypeFor(ext)
            });
        }
        return matches;
    }

    // Silent 1-cue-less VTT used to switch subtitles off without tearing the
    // <track> element out of the player
    let emptySubtitleVttUrlCache = null;
    function emptySubtitleVttUrl() {
        if (!emptySubtitleVttUrlCache) {
            emptySubtitleVttUrlCache = URL.createObjectURL(new Blob(['WEBVTT\n\n'], { type: 'text/vtt' }));
        }
        return emptySubtitleVttUrlCache;
    }

    // Hidden file input: guests load a subtitle from their own device for any
    // video without a sidecar on the host
    let subtitleFileInputElement = null;
    let lastUploadedSubtitleUrl = null;
    function ensureSubtitleFileInput() {
        if (subtitleFileInputElement) {
            subtitleFileInputElement.click();
            return;
        }
        subtitleFileInputElement = document.createElement('input');
        subtitleFileInputElement.type = 'file';
        subtitleFileInputElement.accept = '.srt,.vtt,.ass,.ssa';
        subtitleFileInputElement.style.display = 'none';
        subtitleFileInputElement.addEventListener('change', () => {
            const file = subtitleFileInputElement.files && subtitleFileInputElement.files[0];
            subtitleFileInputElement.value = ''; // allow re-picking the same file later
            if (!file || !artPlayerInstance) return;
            const extMatch = file.name.match(/\.([a-z0-9]+)$/i);
            const ext = extMatch ? extMatch[1].toLowerCase() : '';
            if (!SUBTITLE_EXTENSIONS.includes(ext)) {
                try { artPlayerInstance.notice.show = t.subtitleInvalid; } catch (err) { /* cosmetic */ }
                return;
            }
            if (lastUploadedSubtitleUrl) {
                try { URL.revokeObjectURL(lastUploadedSubtitleUrl); } catch (err) { /* already gone */ }
            }
            lastUploadedSubtitleUrl = URL.createObjectURL(file);
            artPlayerInstance.subtitle = {
                url: lastUploadedSubtitleUrl,
                type: subtitleTypeFor(ext),
                name: file.name
            };
        });
        document.body.appendChild(subtitleFileInputElement);
        subtitleFileInputElement.click();
    }

    const SUBTITLE_ICON_SVG = '<svg width="22" height="22" viewBox="0 0 24 24" fill="none" xmlns="http://www.w3.org/2000/svg"><rect x="2.5" y="4.5" width="19" height="15" rx="3.5" stroke="currentColor" stroke-width="1.6"/><path d="M10.4 10.2c-.4-.5-1-.8-1.7-.8-1.4 0-2.4 1.1-2.4 2.6s1 2.6 2.4 2.6c.7 0 1.3-.3 1.7-.8" stroke="currentColor" stroke-width="1.6" stroke-linecap="round"/><path d="M17.4 10.2c-.4-.5-1-.8-1.7-.8-1.4 0-2.4 1.1-2.4 2.6s1 2.6 2.4 2.6c.7 0 1.3-.3 1.7-.8" stroke="currentColor" stroke-width="1.6" stroke-linecap="round"/></svg>';

    function buildArtPlayer(container, streamUrl, videoItem) {
        if (typeof Artplayer === 'undefined') {
            console.log('ArtPlayer library unavailable, falling back to native player');
            return null;
        }

        const subtitles = findSidecarSubtitles(videoItem);

        const options = {
            container: container,
            url: streamUrl,
            title: videoItem.name,
            volume: 0.7,
            autoplay: true,
            pip: true,
            screenshot: true,
            setting: true,
            flip: true,
            playbackRate: true,
            aspectRatio: true,
            fullscreen: true,
            fullscreenWeb: true,
            miniProgressBar: true,
            mutex: true,
            backdrop: true,
            hotkey: true,
            // Show ArtPlayer's subtitle offset control when a sidecar is loaded
            subtitleOffset: subtitles.length > 0,
            moreVideoAttr: {
                playsInline: true
            },
            settings: []
        };

        if (subtitles.length > 0) {
            options.subtitle = {
                url: subtitles[0].url,
                type: subtitles[0].type,
                name: subtitles[0].name
            };
        }

        const player = new Artplayer(options);

        // Subtitle track selector: Off + every sidecar found next to the video.
        // Registered post-construction so it joins the audio-track entries added
        // later by /api/media-info.
        if (subtitles.length > 0 && player.setting) {
            try {
                player.setting.add({
                    html: t.subtitleTrackLabel,
                    selector: [
                        { html: t.subtitleOff, $off: true },
                        ...subtitles.map((s, i) => ({
                            html: s.name,
                            url: s.url,
                            type: s.type,
                            default: i === 0
                        }))
                    ],
                    onSelect(item) {
                        if (!artPlayerInstance) return item.html;
                        if (item.$off) {
                            artPlayerInstance.subtitle = {
                                url: emptySubtitleVttUrl(),
                                type: 'vtt',
                                name: t.subtitleOff
                            };
                        } else {
                            artPlayerInstance.subtitle = item;
                        }
                        return item.html;
                    }
                });
            } catch (err) {
                console.log('Subtitle track setting unavailable:', err);
            }
        }

        // Settings row + always-visible CC control: pick a subtitle file from
        // this device, for videos that have no sidecar on the host
        if (player.setting) {
            try {
                player.setting.add({
                    html: t.subtitleLoadFile,
                    onClick() {
                        ensureSubtitleFileInput();
                    }
                });
            } catch (err) {
                console.log('Subtitle load setting unavailable:', err);
            }
        }
        if (player.controls && typeof player.controls.add === 'function') {
            try {
                player.controls.add({
                    name: 'airsliceSubtitlePick',
                    position: 'right',
                    index: 25,
                    html: SUBTITLE_ICON_SVG,
                    tooltip: t.subtitlePick,
                    click() {
                        ensureSubtitleFileInput();
                    }
                });
            } catch (err) {
                console.log('Subtitle pick control unavailable:', err);
            }
        }

        // Resume where this file was last watched — same tab, after a refresh,
        // or automatically after a reconnect. No prompts, no clicks.
        player.on('ready', () => {
            const saved = getResumePosition(videoItem.path);
            if (saved > 20 && (!player.duration || saved < player.duration - 15)) {
                try { player.currentTime = saved; } catch (err) { /* seek raced metadata */ }
            }
        });
        player.on('video:timeupdate', () => {
            if (!artPlayerInstance || artPlayerInstance !== player) return;
            saveResumePosition(videoItem.path, player.currentTime, player.duration);
        });
        player.on('video:ended', () => clearResumePosition(videoItem.path));

        // Truthful playback failure: when the browser cannot decode the video track it
        // often still decodes audio, which looks like a black screen with sound
        player.on('error', () => {
            showCodecWarning(t.playbackFailedWarning);
        });

        return player;
    }

    // ============================== Media capability reporting ==============================

    // Video being previewed, so async /api/media-info results can be attached to the
    // right player instance and ignored after the modal has moved on
    let activeVideoPreview = null;

    const VIDEO_CODEC_PROBES = {
        hvc1: 'video/mp4; codecs="hvc1.1.6.L93.B0"',
        hev1: 'video/mp4; codecs="hvc1.1.6.L93.B0"',
        avc1: 'video/mp4; codecs="avc1.42E01E"',
        avc3: 'video/mp4; codecs="avc1.42E01E"',
        av01: 'video/mp4; codecs="av01.0.05M.08"',
        vp09: 'video/mp4; codecs="vp09.00.10.08"',
        mp4v: 'video/mp4; codecs="mp4v.20.8"'
    };

    const VIDEO_CODEC_NAMES = {
        hvc1: 'H.265 (HEVC)',
        hev1: 'H.265 (HEVC)',
        av01: 'AV1',
        vp09: 'VP9',
        mp4v: 'MPEG-4 Visual'
    };

    /**
     * Probes the browser's decoder support for an MP4 fourcc. Returns 'supported',
     * 'unsupported' or 'unknown' (no probe string known) — never guessed.
     */
    function getVideoCodecSupport(fourcc) {
        if (!fourcc) return 'unknown';
        const probe = VIDEO_CODEC_PROBES[fourcc.toLowerCase()];
        if (!probe) return 'unknown';
        try {
            const support = document.createElement('video').canPlayType(probe);
            return support ? 'supported' : 'unsupported';
        } catch (err) {
            return 'unknown';
        }
    }

    function showCodecWarning(message) {
        const warning = document.getElementById('lb-codec-warning');
        if (!warning) return;
        warning.textContent = message;
        warning.classList.remove('hidden');
        warning.classList.remove('codec-info');
    }

    /** Neutral informational note (blue) — used for locked audio track inventories. */
    function showTrackInfo(message) {
        const warning = document.getElementById('lb-codec-warning');
        if (!warning) return;
        warning.textContent = message;
        warning.classList.add('codec-info');
        warning.classList.remove('hidden');
    }

    function hideCodecWarning() {
        const warning = document.getElementById('lb-codec-warning');
        if (warning) warning.classList.add('hidden');
    }

    function showResolutionBadge(info) {
        const badge = document.getElementById('lb-res-badge');
        if (!badge) return;
        const video = info && info.video;
        if (video && video.width > 0 && video.height > 0) {
            badge.innerText = t.sourceResolutionBadge(video.width, video.height);
            badge.classList.remove('hidden');
        } else {
            badge.classList.add('hidden');
        }
    }

    function formatAudioTrackLabel(track) {
        const parts = [`Audio ${track.index + 1}`];
        if (track.language && track.language !== 'und') parts.push(track.language.toUpperCase());
        if (track.codec && track.codec !== 'unknown') parts.push(track.codec.toUpperCase());
        if (track.channels === 2) parts.push('Stereo');
        else if (track.channels >= 6) parts.push('5.1');
        else if (track.channels > 0) parts.push(`${track.channels}ch`);
        return parts.join(' \u00b7 ');
    }

    /**
     * Audio track switching for MP4 files: the server moves the chosen track to the
     * front of the moov box (byte-identical patch, no re-encode), which is the only
     * mechanism that works in every browser because Chromium exposes no audioTracks API.
     */
    function addServerAudioTrackSetting(player, streamUrl, info) {
        activeAudioTrackIndex = 0;

        if (player.setting) {
            player.setting.add({
                html: t.audioTrackLabel,
                selector: info.audioTracks.map(track => ({
                    html: formatAudioTrackLabel(track),
                    index: track.index,
                    default: track.index === 0
                })),
                onSelect(item) {
                    switchAudioTrack(streamUrl, item.index);
                    return item.html;
                }
            });
        }

        // Always-visible control pill: one tap cycles to the next track
        if (player.controls && typeof player.controls.add === 'function') {
            try {
                player.controls.add({
                    name: 'audioTrackPill',
                    position: 'right',
                    index: 30,
                    html: `<span class="ap-audio-pill">${escapeHtml(formatAudioTrackLabel(info.audioTracks[0]))}</span>`,
                    click() {
                        if (!info.audioTracks || info.audioTracks.length < 2) return;
                        const next = (activeAudioTrackIndex + 1) % info.audioTracks.length;
                        switchAudioTrack(streamUrl, next);
                    },
                    mounted(el) {
                        audioPillElement = el;
                    }
                });
            } catch (err) {
                console.log('Audio pill control unavailable:', err);
            }
        }
    }

    function updateAudioPillLabel(audioIndex) {
        if (!audioPillElement) return;
        try {
            const span = audioPillElement.querySelector('.ap-audio-pill');
            const info = lastMediaInfo;
            if (span && info && info.audioTracks && info.audioTracks[audioIndex]) {
                span.textContent = formatAudioTrackLabel(info.audioTracks[audioIndex]);
            }
        } catch (err) {
            console.log('Audio pill label update skipped:', err);
        }
    }

    let audioPillElement = null;
    let activeAudioTrackIndex = 0;

    function switchAudioTrack(streamUrl, audioIndex) {
        if (!artPlayerInstance) return;
        const resumeTime = artPlayerInstance.currentTime || 0;
        const wasPaused = artPlayerInstance.paused;
        if (activeVideoPreview) activeVideoPreview.audioIndex = audioIndex;
        activeAudioTrackIndex = audioIndex;
        updateAudioPillLabel(audioIndex);

        Promise.resolve(artPlayerInstance.switchUrl(`${streamUrl}&audio=${audioIndex}`))
            .then(() => {
                if (!artPlayerInstance) return;
                artPlayerInstance.currentTime = resumeTime;
                if (!wasPaused) artPlayerInstance.play();
            })
            .catch(() => {
                showCodecWarning(t.audioSwitchFailed);
            });
    }

    /** Fallback for non-MP4 containers: the browser's own audioTracks API when present. */
    function addNativeAudioTrackSetting(player) {
        player.on('ready', () => {
            try {
                const media = player.video;
                const tracks = media.audioTracks ? Array.from(media.audioTracks) : [];
                if (tracks.length > 1) {
                    player.setting.add({
                        html: t.audioTrackLabel,
                        selector: tracks.map((track, i) => ({
                            html: track.label || `${i + 1}`,
                            trackIndex: i,
                            default: track.enabled
                        })),
                        onSelect(item) {
                            tracks.forEach((track, i) => { track.enabled = i === item.trackIndex; });
                            return item.html;
                        }
                    });
                }
            } catch (err) {
                console.log('Audio track detection unsupported:', err);
            }
        });
    }

    /**
     * Fetches the file's track inventory and attaches everything it enables: the
     * source resolution badge, a decoder warning for codecs this browser cannot
     * play, and the audio track selector (server-side for MP4, native otherwise).
     */
    let lastMediaInfo = null;

    function attachMediaInfoFeatures(player, streamUrl, videoItem) {
        const previewPath = videoItem.path;
        activeVideoPreview = { path: previewPath, streamUrl: streamUrl, audioIndex: 0 };
        lastMediaInfo = null;
        audioPillElement = null;

        fetch(`/api/media-info?path=${encodeURIComponent(videoItem.path)}`)
            .then(res => (res.ok ? res.json() : null))
            .then(info => {
                if (!info) return;
                if (!activeVideoPreview || activeVideoPreview.path !== previewPath) return;

                lastMediaInfo = info;
                showResolutionBadge(info);

                // Track badge in the lightbox header (e.g. "3 audio tracks")
                const trackBadge = document.getElementById('lb-track-badge');
                if (trackBadge) {
                    if (info.audioTracks && info.audioTracks.length > 1) {
                        trackBadge.innerText = `${info.audioTracks.length} audio`;
                        trackBadge.classList.remove('hidden');
                    } else {
                        trackBadge.classList.add('hidden');
                    }
                }

                if (info.container === 'mp4' && info.switchable !== false) {
                    const codecSupport = getVideoCodecSupport(info.video && info.video.codec);
                    if (codecSupport === 'unsupported') {
                        const codecName = VIDEO_CODEC_NAMES[(info.video.codec || '').toLowerCase()] || 'this';
                        showCodecWarning(t.codecUnsupportedWarning(codecName));
                    }
                    if (info.audioTracks && info.audioTracks.length > 1) {
                        addServerAudioTrackSetting(player, streamUrl, info);
                    }
                } else if (info.audioTracks && info.audioTracks.length > 1) {
                    // Non-MP4 containers: browsers lock onto the first audio track and
                    // expose no switching API, so this stays honest instead of fake.
                    showTrackInfo(t.audioTracksLocked(info.audioTracks.length));
                }
            })
            .catch(err => console.log('media-info unavailable:', err));
    }

    function resetMediaPlayers() {
        // Remember where this video was before teardown so the same file —
        // and a reconnect resume — picks up exactly here.
        if (artPlayerInstance && activeVideoPreview) {
            saveResumePosition(activeVideoPreview.path, artPlayerInstance.currentTime, artPlayerInstance.duration);
        }

        const audioPlayer = document.getElementById('lb-audio-player');
        const imagePlayer = document.getElementById('lb-image-player');
        const graphicThumb = document.getElementById('lb-graphic-thumb');

        destroyArtPlayer();

        activeVideoPreview = null;
        lastMediaInfo = null;
        audioPillElement = null;
        hideCodecWarning();
        const resBadge = document.getElementById('lb-res-badge');
        if (resBadge) resBadge.classList.add('hidden');
        const trackBadge = document.getElementById('lb-track-badge');
        if (trackBadge) trackBadge.classList.add('hidden');

        if (audioPlayer) {
            audioPlayer.pause();
            audioPlayer.removeAttribute('src');
            audioPlayer.load();
        }

        if (imagePlayer) {
            imagePlayer.src = '';
        }

        if (graphicThumb) {
            graphicThumb.src = '';
        }

        // Belt-and-braces sweep: any stray media element inside the lightbox
        // stops immediately, so audio can never outlive a closed modal.
        const lightboxModal = document.getElementById('lightbox-modal');
        if (lightboxModal) {
            lightboxModal.querySelectorAll('video, audio').forEach((el) => {
                try { el.pause(); } catch (err) { /* already stopped */ }
            });
        }
    }

    function closeLightboxModal(triggeredByPopstate = false) {
        const lightboxModal = document.getElementById('lightbox-modal');
        if (!lightboxModal || lightboxModal.classList.contains('hidden')) return;

        // If closed directly by user clicking close button or background (not via browser popstate)
        if (!triggeredByPopstate && window.history.state && window.history.state.isModal) {
            window.history.back();
            return;
        }

        resetMediaPlayers();
        // The viewer is gone: neighbor blobs have no consumer left, so drop
        // them instead of holding decoded image memory for the whole session.
        lbReleaseBlobs();
        lbNavToken++;

        const btnPrevImg = document.getElementById('lb-btn-prev-img');
        const btnNextImg = document.getElementById('lb-btn-next-img');
        const lbImgCounter = document.getElementById('lb-img-counter');

        if (btnPrevImg) btnPrevImg.classList.add('hidden');
        if (btnNextImg) btnNextImg.classList.add('hidden');
        if (lbImgCounter) lbImgCounter.classList.add('hidden');

        lightboxModal.classList.add('hidden');
    }

    function openFilePreviewModal(item) {
        const lightboxModal = document.getElementById('lightbox-modal');
        const lbTitle = document.getElementById('lb-title');
        const lbIcon = document.getElementById('lb-icon');
        const lbBtnDownload = document.getElementById('lb-btn-download');
        const lbBtnNewTab = document.getElementById('lb-btn-newtab');
        const lbImgCounter = document.getElementById('lb-img-counter');

        const btnPrevImg = document.getElementById('lb-btn-prev-img');
        const btnNextImg = document.getElementById('lb-btn-next-img');

        const theaterLayout = document.getElementById('lb-theater-layout');
        const splitLayout = document.getElementById('lb-split-layout');

        const artContainer = document.getElementById('lb-artplayer-container');
        const imagePlayer = document.getElementById('lb-image-player');

        const metaName = document.getElementById('lb-meta-name');
        const metaSize = document.getElementById('lb-meta-size');
        const metaType = document.getElementById('lb-meta-type');
        const metaDate = document.getElementById('lb-meta-date');
        const metaPath = document.getElementById('lb-meta-path');
        const splitDownloadBtn = document.getElementById('lb-split-download-btn');

        const graphicIcon = document.getElementById('lb-graphic-icon');
        const graphicThumb = document.getElementById('lb-graphic-thumb');
        const audioContainer = document.getElementById('lb-audio-container');
        const audioPlayer = document.getElementById('lb-audio-player');

        if (!lightboxModal) return;

        // Reset previous media state without closing the modal or triggering history.back()
        resetMediaPlayers();

        if (lbIcon) lbIcon.innerHTML = ICON_SVGS[getFileIconKind(item)] || ICON_SVGS.file;
        if (lbTitle) lbTitle.innerText = item.name;

        const downloadUrl = `/api/download?path=${encodeURIComponent(item.path)}`;
        const inlineViewUrl = `/api/view?path=${encodeURIComponent(item.path)}`;
        const videoStreamUrl = `/api/stream?path=${encodeURIComponent(item.path)}`;

        if (lbBtnDownload) {
            lbBtnDownload.href = downloadUrl;
            lbBtnDownload.innerText = t.downloadBtnText;
        }

        const lbFooterInfo = document.getElementById('lb-footer-info');
        if (lbFooterInfo) lbFooterInfo.innerText = t.footerInfo;

        const lbMetaHeading = document.getElementById('lb-meta-heading');
        const lbLblName = document.getElementById('lb-lbl-name');
        const lbLblSize = document.getElementById('lb-lbl-size');
        const lbLblType = document.getElementById('lb-lbl-type');
        const lbLblDate = document.getElementById('lb-lbl-date');
        const lbLblPath = document.getElementById('lb-lbl-path');

        if (lbMetaHeading) lbMetaHeading.innerText = t.metaHeading;
        if (lbLblName) lbLblName.innerText = t.metaName;
        if (lbLblSize) lbLblSize.innerText = t.metaSize;
        if (lbLblType) lbLblType.innerText = t.metaMime;
        if (lbLblDate) lbLblDate.innerText = t.metaModified;
        if (lbLblPath) lbLblPath.innerText = t.metaPath;

        // Check if file can be opened/viewed inline natively in browser
        const inlineAction = getInlineViewAction(item);
        if (inlineAction && lbBtnNewTab) {
            lbBtnNewTab.innerText = inlineAction.label;
            lbBtnNewTab.href = inlineAction.url;
            lbBtnNewTab.classList.remove('hidden');
        } else if (lbBtnNewTab) {
            lbBtnNewTab.classList.add('hidden');
        }

        // Layout Selection
        if (item.isMediaVideo) {
            // Case A: Video Theater Layout with MX-style controls (ArtPlayer)
            theaterLayout.classList.remove('hidden');
            splitLayout.classList.add('hidden');

            if (lbBtnDownload) lbBtnDownload.classList.remove('hidden');

            if (artContainer) artContainer.classList.remove('hidden');
            imagePlayer.classList.add('hidden');

            artPlayerInstance = buildArtPlayer(artContainer, videoStreamUrl, item);
            if (!artPlayerInstance) {
                console.log('ArtPlayer unavailable; video cannot be played inline');
            } else {
                // Track inventory, source resolution and decoder warnings arrive async
                attachMediaInfoFeatures(artPlayerInstance, videoStreamUrl, item);
            }

        } else if (item.isMediaImage) {
            // Case B: Image Theater Layout with Next / Previous Image Navigation
            theaterLayout.classList.remove('hidden');
            splitLayout.classList.add('hidden');

            if (lbBtnDownload) lbBtnDownload.classList.remove('hidden');

            imagePlayer.classList.remove('hidden');
            if (artContainer) artContainer.classList.add('hidden');

            imagePlayer.src = lbUrlFor(item);

            // Setup Image Next / Previous List & Index based on current sorted view
            const sortedItems = getSortedItems(currentFolderItems);
            currentImagesList = sortedItems.filter(i => i.isMediaImage || (i.mimeType && i.mimeType.startsWith('image/')));
            currentImageIndex = currentImagesList.findIndex(i => i.path === item.path);

            // Warm both neighbors: the first arrow-key press then lands on an
            // already-fetched frame instead of waiting on the network.
            if (currentImagesList.length > 1) {
                lbPrefetch(currentImagesList[(currentImageIndex + 1) % currentImagesList.length]);
                lbPrefetch(currentImagesList[(currentImageIndex - 1 + currentImagesList.length) % currentImagesList.length]);
            }

            if (currentImagesList.length > 1) {
                if (btnPrevImg) btnPrevImg.classList.remove('hidden');
                if (btnNextImg) btnNextImg.classList.remove('hidden');
                if (lbImgCounter) {
                    lbImgCounter.innerText = `${currentImageIndex + 1} / ${currentImagesList.length}`;
                    lbImgCounter.classList.remove('hidden');
                }
            } else {
                if (btnPrevImg) btnPrevImg.classList.add('hidden');
                if (btnNextImg) btnNextImg.classList.add('hidden');
                if (lbImgCounter) {
                    lbImgCounter.innerText = `1 / 1`;
                    lbImgCounter.classList.remove('hidden');
                }
            }

        } else {
            // Case C: Split Metadata Layout for Documents, Audio, Archives, Code
            theaterLayout.classList.add('hidden');
            splitLayout.classList.remove('hidden');

            // Hide top header download button to avoid duplicate button in split view
            if (lbBtnDownload) lbBtnDownload.classList.add('hidden');

            // Metadata Panel
            if (metaName) metaName.innerText = item.name;
            if (metaSize) metaSize.innerText = `${item.formattedSize} (${item.sizeBytes.toLocaleString()} bytes)`;
            if (metaType) metaType.innerText = item.mimeType || 'application/octet-stream';
            if (metaDate) metaDate.innerText = item.formattedDate;
            if (metaPath) metaPath.innerText = item.path;
            if (splitDownloadBtn) {
                splitDownloadBtn.href = downloadUrl;
                splitDownloadBtn.innerText = t.downloadFile;
            }

            // Graphic / Audio / Thumbnail Panel
            const isAudio = isAudioFile(item);

            if (isAudio) {
                graphicIcon.innerHTML = ICON_SVGS.audio;
                graphicIcon.classList.remove('hidden');
                graphicThumb.classList.add('hidden');
                audioContainer.classList.remove('hidden');

                if (audioPlayer) {
                    audioPlayer.src = inlineViewUrl;
                    audioPlayer.play().catch(e => console.log('Audio autoplay deferred:', e));
                }
            } else {
                audioContainer.classList.add('hidden');

                // Try rendering thumbnail with native async decoding
                const thumbUrl = `/api/thumbnail?path=${encodeURIComponent(item.path)}`;
                graphicThumb.loading = 'lazy';
                graphicThumb.decoding = 'async';
                graphicThumb.src = thumbUrl;
                graphicThumb.onload = () => {
                    graphicThumb.classList.remove('hidden');
                    graphicIcon.classList.add('hidden');
                };
                graphicThumb.onerror = () => {
                    graphicThumb.classList.add('hidden');
                    graphicIcon.innerHTML = ICON_SVGS[getFileIconKind(item)] || ICON_SVGS.file;
                    graphicIcon.classList.remove('hidden');
                };
            }
        }

        lightboxModal.classList.remove('hidden');

        // Push modal state so hardware/gesture Back button on mobile closes lightbox without exiting browser
        if (!window.history.state || !window.history.state.isModal) {
            window.history.pushState({ folderPath: currentPath, isModal: true, modalType: 'lightbox' }, '', window.location.href);
        }
    }

    function getInlineViewAction(item) {
        if (!item || !item.name) return null;
        const name = item.name.toLowerCase();
        const mime = (item.mimeType || '').toLowerCase();

        if (item.isMediaImage || mime.startsWith('image/')) {
            return { label: currentLang === 'ar' ? 'عرض الصورة كاملة' : 'View Full Image', url: `/api/view?path=${encodeURIComponent(item.path)}` };
        }
        if (item.isMediaVideo || mime.startsWith('video/')) {
            return { label: currentLang === 'ar' ? 'فتح بث الفيديو' : 'Open Video Stream', url: `/api/stream?path=${encodeURIComponent(item.path)}` };
        }
        if (isAudioFile(item)) {
            return { label: currentLang === 'ar' ? 'تشغيل المقطع الصوتي' : 'Open Audio Track', url: `/api/view?path=${encodeURIComponent(item.path)}` };
        }
        if (name.endsWith('.pdf') || mime === 'application/pdf') {
            return { label: currentLang === 'ar' ? 'فتح ملف PDF' : 'Open PDF', url: `/api/view?path=${encodeURIComponent(item.path)}` };
        }
        if (mime.startsWith('text/') || name.endsWith('.txt') || name.endsWith('.log') ||
            name.endsWith('.md') || name.endsWith('.json') || name.endsWith('.html') ||
            name.endsWith('.css') || name.endsWith('.js') || name.endsWith('.kt') ||
            name.endsWith('.java') || name.endsWith('.py') || name.endsWith('.xml') || name.endsWith('.csv')) {
            return { label: currentLang === 'ar' ? 'فتح الملف النصي' : 'View Text File', url: `/api/view?path=${encodeURIComponent(item.path)}` };
        }

        return null;
    }

    function triggerZipDownload(folderPath) {
        showInfoToast(t.streamingZipToast, 4000);
        const url = folderPath ? `/download-zip?paths=${encodeURIComponent(folderPath)}` : '/download-zip?paths=';

        const anchor = document.createElement('a');
        anchor.href = url;
        anchor.setAttribute('download', '');
        document.body.appendChild(anchor);
        anchor.click();
        document.body.removeChild(anchor);
    }

    function showInfoToast(message, durationMs = 3000) {
        const toast = document.getElementById('info-toast');
        const infoText = document.getElementById('info-text');
        if (toast && infoText) {
            infoText.innerText = message;
            toast.classList.remove('hidden');
            setTimeout(() => {
                toast.classList.add('hidden');
            }, durationMs);
        }
    }

    function initDragAndDrop() {
        const dragOverlay = document.getElementById('drag-overlay');

        window.addEventListener('dragenter', (e) => {
            e.preventDefault();
            dragCounter++;
            if (dragOverlay) dragOverlay.classList.remove('hidden');
        });

        window.addEventListener('dragover', (e) => {
            e.preventDefault();
        });

        window.addEventListener('dragleave', (e) => {
            e.preventDefault();
            dragCounter--;
            if (dragCounter <= 0 && dragOverlay) {
                dragOverlay.classList.add('hidden');
                dragCounter = 0;
            }
        });

        window.addEventListener('drop', (e) => {
            e.preventDefault();
            dragCounter = 0;
            if (dragOverlay) dragOverlay.classList.add('hidden');

            const files = e.dataTransfer ? e.dataTransfer.files : null;
            if (files && files.length > 0) {
                handleFilesUploadQueue(files);
            }
        });
    }

    async function handleFilesUploadQueue(files) {
        for (let i = 0; i < files.length; i++) {
            await uploadSingleFile(files[i]);
        }
        await loadStorageStats();

        // Uploaded files land in the current folder; return to that plain listing
        const input = document.getElementById('search-input');
        if (input) input.value = '';
        searchQuery = '';
        setFilterPill('all');
        activeSearch = null;
        await loadFolder(currentPath);
    }

    /** Asks the host for permission to send one file, polling until the host
     *  approves/denies (or a timeout lapses). Resolves {ok, requestId, error}. */
    async function requestUploadApproval(file) {
        try {
            const params = `filename=${encodeURIComponent(file.name)}&size=${file.size}`;
            const res = await fetch(`/api/upload-request?${params}`, { method: 'POST' });
            const data = await res.json().catch(() => ({}));
            if (!res.ok) {
                return { ok: false, error: data.error || `HTTP ${res.status}` };
            }
            if (!data.requestId) {
                return { ok: false, error: 'No approval id returned' };
            }

            // Poll the approval status: the host card is live on the phone.
            const deadline = Date.now() + 60000;
            while (Date.now() < deadline) {
                await new Promise(r => setTimeout(r, 900));
                const st = await fetch(`/api/upload-status?requestId=${encodeURIComponent(data.requestId)}`);
                const sd = await st.json().catch(() => ({}));
                if (sd.status === 'APPROVED') return { ok: true, requestId: data.requestId };
                if (sd.status === 'DENIED') return { ok: false, error: t.uploadDeniedByHost };
            }
            return { ok: false, error: t.uploadApprovalTimeout };
        } catch (err) {
            return { ok: false, error: err.message };
        }
    }

    function uploadSingleFile(file) {
        if (!hostUploadAllowed) {
            showInfoToast(t.uploadsBlockedByHost, 4000);
            return Promise.resolve();
        }
        return new Promise(async (resolve) => {
            const toast = document.getElementById('upload-toast');
            const filenameEl = document.getElementById('upload-filename');
            const speedEl = document.getElementById('upload-speed');
            const barEl = document.getElementById('upload-bar');

            if (toast) toast.classList.remove('hidden');
            if (filenameEl) filenameEl.innerText = file.name;
            if (barEl) barEl.style.width = '0%';
            if (speedEl) speedEl.innerText = t.uploadAskingHost;

            // The host must approve the transfer before any byte leaves the browser
            const approval = await requestUploadApproval(file);
            if (!approval.ok) {
                if (speedEl) speedEl.innerText = approval.error || t.uploadFailed;
                if (barEl) barEl.style.width = '0%';
                showInfoToast(approval.error || t.uploadFailed, 4000);
                setTimeout(() => { if (toast) toast.classList.add('hidden'); }, 2500);
                resolve();
                return;
            }
            if (speedEl) speedEl.innerText = t.uploadHostApproved;

            const xhr = new XMLHttpRequest();
            const targetDirParam = currentPath ? `&dir=${encodeURIComponent(currentPath)}` : '';
            const uploadUrl = `/api/upload?requestId=${encodeURIComponent(approval.requestId)}&filename=${encodeURIComponent(file.name)}${targetDirParam}`;

            const startTime = Date.now();
            let lastLoaded = 0;
            let lastTime = startTime;

            xhr.upload.onprogress = (e) => {
                if (e.lengthComputable && e.total > 0) {
                    const now = Date.now();
                    const totalElapsedSec = Math.max(0.1, (now - startTime) / 1000);
                    const stepElapsedSec = Math.max(0.1, (now - lastTime) / 1000);

                    // Calculate instant and average transfer speed
                    const stepBytes = e.loaded - lastLoaded;
                    const instantSpeed = stepBytes / stepElapsedSec;
                    const avgSpeed = e.loaded / totalElapsedSec;

                    // Smooth speed metric
                    const currentSpeed = (instantSpeed * 0.7) + (avgSpeed * 0.3);

                    lastLoaded = e.loaded;
                    lastTime = now;

                    const percent = Math.round((e.loaded / e.total) * 100);

                    // Speed formatting
                    let speedText = '';
                    if (currentSpeed >= 1024 * 1024) {
                        speedText = `${(currentSpeed / (1024 * 1024)).toFixed(1)} MB/s`;
                    } else {
                        speedText = `${Math.round(currentSpeed / 1024)} KB/s`;
                    }

                    // ETA formatting
                    const remainingBytes = e.total - e.loaded;
                    let etaText = '';
                    if (currentSpeed > 0) {
                        const etaSec = Math.ceil(remainingBytes / currentSpeed);
                        if (etaSec < 60) {
                            etaText = `ETA: ${etaSec}s`;
                        } else {
                            const mins = Math.floor(etaSec / 60);
                            etaText = `ETA: ${mins}m ${etaSec % 60}s`;
                        }
                    }

                    if (barEl) barEl.style.width = `${percent}%`;
                    if (speedEl) speedEl.innerText = `${speedText} • ${percent}% • ${etaText}`;
                }
            };

            xhr.onload = () => {
                if (barEl) barEl.style.width = '100%';
                if (speedEl) speedEl.innerText = t.uploadComplete;
                setTimeout(() => {
                    if (toast) toast.classList.add('hidden');
                    resolve();
                }, 1000);
            };

            xhr.onerror = () => {
                if (speedEl) speedEl.innerText = t.uploadFailed;
                setTimeout(() => {
                    if (toast) toast.classList.add('hidden');
                    resolve();
                }, 2000);
            };

            xhr.open('POST', uploadUrl, true);
            xhr.send(file);
        });
    }

    /**
     * PIN-less pairing handshake: when the host disabled the PIN requirement the
     * server still expects every guest to carry the session cookie, so we grab
     * one once at boot. This keeps the host's connected-device list accurate
     * (one stable session per browser instead of an entry per request) and lets
     * the server ignore random LAN probes that never complete the handshake.
     * With the PIN enabled the endpoint answers without a cookie and we simply
     * fall through to the normal pairing sheet.
     */
    async function ensureGuestSession() {
        if (!serverRequirePin) {
            try {
                await fetch('/auth/check-approval', { cache: 'no-store' });
            } catch (err) {
                console.log('Guest handshake skipped:', err);
            }
        }
    }

    /**
     * Remembered-device resume (Task 5.3): a browser that paired before
     * carries the long-lived airslice_device cookie the host issued at the
     * last successful pairing. One POST re-opens the session without the
     * pairing sheet; 401 simply means "pair again".
     */
    async function tryResumeRememberedSession() {
        try {
            const res = await fetch('/auth/resume', { method: 'POST', cache: 'no-store' });
            if (res.ok) {
                const data = await res.json();
                if (data && data.success && data.resumed) {
                    hasEverAuthenticated = true;
                    return true;
                }
            }
        } catch (err) { /* the pairing sheet covers this path */ }
        return false;
    }

    async function loadInitialData() {
        await loadServerInfo();
        await ensureGuestSession();
        // A remembered device silently re-enters; a fresh one still sees the
        // pairing sheet the first time only.
        await tryResumeRememberedSession();
        await loadStorageStats();
        // Check if browser was loaded or refreshed with a specific ?dir= URL
        const urlParams = new URLSearchParams(window.location.search);
        const initialDir = urlParams.get('dir') || null;
        window.history.replaceState({ folderPath: initialDir, isRoot: !initialDir }, '', window.location.href);
        await loadFolder(initialDir, false);
    }

    async function loadStorageStats() {
        try {
            const res = await fetch('/api/storage');
            if (res.status === 401) return;

            const data = await res.json();
            const storageText = document.getElementById('storage-text');
            const storageBar = document.getElementById('storage-bar');

            if (storageText && storageBar) {
                storageText.innerText = t.storageFormat(data.formattedFree, data.formattedTotal);
                storageBar.style.width = `${data.usedPercentage}%`;
            }
        } catch (err) {
            console.error('Failed to load storage stats:', err);
        }
    }

    // ==============================
    // Progressive NDJSON streams (folder listings + recursive search)
    // ==============================

    function abortActiveStream() {
        if (activeStreamController) {
            activeStreamController.abort();
            activeStreamController = null;
        }
        if (streamRenderTimer) {
            clearTimeout(streamRenderTimer);
            streamRenderTimer = null;
        }
        if (folderRetryTimer) {
            clearTimeout(folderRetryTimer);
            folderRetryTimer = null;
        }
    }

    /** Splits a transit-mangled line into its top-level JSON values. A middlebox
     *  that rebuilds the response body through a text pipeline can strip the
     *  newline separators between NDJSON records while keeping the records
     *  themselves byte-perfect (measured on the field: the phone's done record
     *  reported sentItems=31, the browser parsed exactly ONE unreadable line
     *  starting at the first item — all 31 items arrived glued together).
     *  Scanning for balanced braces while honoring string escapes recovers
     *  every intact record; garbage between records (chunk-size glue, stray
     *  control bytes) is skipped. */
    function splitGluedRecords(line) {
        const records = [];
        let depth = 0;
        let start = -1;
        let inString = false;
        let escaped = false;
        for (let i = 0; i < line.length; i++) {
            const c = line[i];
            if (inString) {
                if (escaped) escaped = false;
                else if (c === '\\') escaped = true;
                else if (c === '"') inString = false;
                continue;
            }
            if (c === '"') { inString = true; continue; }
            if (c === '{' || c === '[') {
                if (depth === 0) start = i;
                depth++;
            } else if (c === '}' || c === ']') {
                if (depth > 0) depth--;
                if (depth === 0 && start >= 0) {
                    try { records.push(JSON.parse(line.slice(start, i + 1))); } catch (_) { /* skip unparseable fragment */ }
                    start = -1;
                }
            }
        }
        return records;
    }

    /** Reads a newline-delimited JSON body, invoking handlers as records arrive.
     *  A stream that ends without its final {done:true} record — the classic
     *  USB-tether truncation — now throws instead of silently looking empty. */
    async function consumeNdjsonStream(response, handlers, stats) {
        const reader = response.body.getReader();
        const decoder = new TextDecoder();
        let buffer = '';
        let sawHeader = false;
        let sawDone = false;
        let parseErrors = 0;

        // One record per newline. A line that fails JSON.parse is not given up
        // on: its top-level records are extracted individually, which recovers
        // listings whose separators a middlebox stripped in transit.
        const handleRecord = (line) => {
            const dispatch = (record) => {
                if (record.header) {
                    sawHeader = true;
                    handlers.onHeader(record);
                }
                else if (record.done) {
                    sawDone = true;
                    handlers.onDone(record);
                }
                else handlers.onItem(record);
            };

            try {
                const record = JSON.parse(line);
                // Bare chunk-head numbers/booleans from visible framing parse as
                // valid JSON but are not records — only dispatch real objects.
                if (record && typeof record === 'object') dispatch(record);
                return;
            } catch (err) { /* not a clean line — try record salvage below */ }

            const recovered = splitGluedRecords(line);
            if (recovered.length > 0) {
                if (stats) stats.glueRecovered = (stats.glueRecovered || 0) + recovered.length;
                console.warn(`Recovered ${recovered.length} listing record(s) from a ${line.length}-char line whose separators were stripped in transit`);
                for (const rec of recovered) {
                    if (rec && typeof rec === 'object' && !Array.isArray(rec)) dispatch(rec);
                }
                return;
            }

            // A bare chunk-size line (hex only) is framing debris from a
            // framing-stripping middlebox — not a lost record; skip quietly.
            if (/^[0-9a-fA-F]{1,8}$/.test(line)) return;

            parseErrors++;
            // Log enough of the line to diagnose the wire from the guest's
            // devtools — the defect usually hides past the card's 160-char
            // preview, and the full length says whether the whole body arrived.
            console.warn('Dropping malformed stream line (length ' + line.length + '):', line.slice(0, 2000));
            if (stats) {
                stats.parseErrors = parseErrors;
                if (!stats.firstMalformed) {
                    stats.firstMalformed = line.slice(0, 160);
                    stats.firstMalformedLength = line.length;
                }
            }
        };

        while (true) {
            const { done, value } = await reader.read();
            if (done) break;
            buffer += decoder.decode(value, { stream: true });

            let newlineIndex;
            while ((newlineIndex = buffer.indexOf('\n')) >= 0) {
                const line = buffer.slice(0, newlineIndex).trim();
                buffer = buffer.slice(newlineIndex + 1);
                if (!line) continue;
                handleRecord(line);
            }
        }

        // Flush the decoder and parse what the body ended with — a record
        // without a trailing newline (a stripped terminator, a close-delimited
        // body cut short of one byte) must not silently vanish.
        buffer += decoder.decode();
        const tailLine = buffer.trim();
        if (tailLine) handleRecord(tailLine);

        if (stats) {
            stats.parseErrors = parseErrors;
        }

        if (!sawHeader || !sawDone) {
            const err = new Error(sawHeader ? t.streamTruncated : 'Listing stream never started');
            err.truncated = true;
            err.parseErrors = parseErrors;
            throw err;
        }
        if (parseErrors > 0) {
            console.warn(`Folder stream carried ${parseErrors} malformed line(s)`);
        }
    }

    /** Cheap identity of a painted listing: folder, diagnostic state, active
     *  filter and item paths/mtimes. Same signature = already on screen. */
    function folderSignature(header, items) {
        const h = header || {};
        const parts = [
            h.currentPath || '',
            h.permissionLimited ? 'L' : '-',
            h.diagnostic || '',
            currentMediaFilter,
            searchQuery || '',
        ];
        for (const it of (items || [])) parts.push(`${it.path}|${it.lastModified || 0}|${it.sizeBytes || 0}`);
        return parts.join('\u0001');
    }

    async function loadFolder(targetPath, pushHistory = true, isRetry = false) {
        // Clear selection on folder navigation
        selectedItemsMap.clear();
        updateBatchBar();
        abortActiveStream();
        activeSearch = null;
        if (!isRetry) { folderRetryAttempt = 0; wireCutStrikes = 0; }

        activeStreamController = new AbortController();
        const signal = activeStreamController.signal;

        const grid = document.getElementById('grid');
        const itemCount = document.getElementById('item-count');
        const modal = document.getElementById('login-modal');
        const btnNavBack = document.getElementById('btn-nav-back');

        // Cache-first: a previously browsed folder paints instantly from the
        // session cache and stays on screen while the network revalidates it.
        const cached = !isRetry ? getCachedFolder(targetPath) : null;
        if (cached && grid) {
            renderCachedFolder(cached, pushHistory, btnNavBack);
        }

        // A grid already showing cards for this view is NEVER blanked: the new
        // listing buffers and swaps in atomically when it arrives, so silent
        // retries and reconnects cannot flash the page empty.
        const paintedCards = grid ? grid.querySelectorAll('.item-card').length : 0;
        if (grid && !cached && paintedCards === 0) {
            grid.innerHTML = `<div class="loading-spinner">${t.scanningFolder}</div>`;
        }
        if (itemCount && !cached) itemCount.innerText = t.itemsBadge(0);
        if (!cached) setLiveStatus(null);

        const url = targetPath
            ? `/api/files?path=${encodeURIComponent(targetPath)}`
            : '/api/files';

        const streamedItems = [];
        const streamStats = { parseErrors: 0, glueRecovered: 0, firstMalformed: '', firstMalformedLength: 0 };
        const seenPaths = cached ? new Set(cached.items.map(i => i.path)) : null;

        try {
            const res = await fetch(url, { signal });

            if (res.status === 401) {
                // Session lost (token rotated, server restart): re-pairing is
                // legitimate now, so the lock button opens the sheet again.
                hasEverAuthenticated = false;
                if (modal) modal.classList.remove('hidden');
                return;
            }
            if (!res.ok) {
                // Surface the server's actual error text — a boundary rejection or
                // internal failure must never masquerade as an empty folder.
                let detail = '';
                let errorCode = '';
                try {
                    const body = await res.json();
                    detail = body && body.error ? body.error : '';
                    errorCode = body && body.code ? body.code : '';
                } catch (_) { /* body was not JSON */ }
                if (errorCode === 'DEVICE_BLOCKED') {
                    // Blocked mid-session: the interface stops pretending to
                    // browse and shows the dedicated blocked state instead.
                    if (grid) grid.innerHTML = blockedDeviceCardHtml();
                    if (itemCount) itemCount.innerText = t.itemsBadge(0);
                    return;
                }
                if (grid) {
                    grid.innerHTML = folderProblemCardHtml(res.status, detail);
                    wireRetryButton(targetPath, pushHistory);
                }
                if (itemCount) itemCount.innerText = t.itemsBadge(0);
                return;
            }

            if (modal) modal.classList.add('hidden');
            folderRetryAttempt = 0;
            setOnline(true);
            hasEverAuthenticated = true;

            await consumeNdjsonStream(res, {
                onHeader(header) {
                    currentPath = header.currentPath;
                    currentFolderData = header;
                    permissionLimitedFlag = !!header.permissionLimited;
                    setLiveStatus(null);

                    // Update Back button visibility (hidden only at storage root)
                    if (btnNavBack) {
                        btnNavBack.classList.toggle('hidden', !header.parentPath);
                    }

                    // Sync with browser history state so mobile hardware back navigates up
                    if (pushHistory) {
                        const stateObj = { folderPath: header.currentPath, isRoot: !header.parentPath };
                        const displayUrl = header.currentPath ? `?dir=${encodeURIComponent(header.currentPath)}` : window.location.pathname;
                        window.history.pushState(stateObj, '', displayUrl);
                    }

                    updateBreadcrumbs(header.currentPath);
                    // While revalidating over an already-painted view the grid
                    // is left untouched — no flash, no reset.
                    if (grid && !cached && paintedCards === 0) grid.innerHTML = '';
                },
                onItem(item) {
                    streamedItems.push(item);
                    if (seenPaths && seenPaths.has(item.path)) return;
                    // Progressive paint only for a genuinely fresh folder; a
                    // painted view buffers and swaps atomically on completion.
                    if (paintedCards === 0) appendItemCard(item, {});
                    if (itemCount) itemCount.innerText = t.itemsBadge(streamedItems.length);
                },
                onDone(record) {
                    // Truth-in-wire check: the phone's own done record says how many
                    // items it sent. If fewer arrived than it claims, the response was
                    // cut in transit — never cache or paint that as an "empty folder".
                    const reported = Number(record && record.totalItems != null
                        ? record.totalItems
                        : (currentFolderData && currentFolderData.totalItems) || 0);
                    if (reported > streamedItems.length) {
                        wireCutStrikes++;
                        wireCutLast = {
                            got: streamedItems.length,
                            want: reported,
                            sent: record && record.sentItems != null ? Number(record.sentItems) : null,
                            parseErrors: streamStats.parseErrors || 0,
                            glueRecovered: streamStats.glueRecovered || 0,
                            sample: streamStats.firstMalformed || '',
                            sampleLength: streamStats.firstMalformedLength || 0
                        };
                        if (grid && !cached) {
                            if (wireCutStrikes >= 3) {
                                grid.innerHTML = wireCutCardHtml();
                                wireRetryButton(targetPath, pushHistory);
                            } else {
                                grid.innerHTML = `<div class="loading-spinner">${t.streamTruncated}</div>`;
                            }
                        }
                        scheduleFolderRetry(targetPath, pushHistory, true);
                        return;
                    }
                    wireCutStrikes = 0;
                    currentFolderItems = streamedItems;
                    storeFolderCache(targetPath, currentFolderData, streamedItems);
                    if (folderSignature(currentFolderData, streamedItems) === lastPaintedFolderSig) {
                        // The screen already shows exactly this listing — keep it.
                        setLiveStatus(null);
                    } else {
                        renderGrid();
                    }
                }
            }, streamStats);

        } catch (err) {
            if (err.name === 'AbortError') return;

            if (err.truncated) {
                // The phone IS reachable but the listing stream died halfway — a
                // transfer glitch, not an outage. Retry quietly without tripping
                // the offline banner machinery, keeping whatever is on screen
                // (cached paint or the truncation notice) until the retry lands.
                if (grid && !cached) {
                    grid.innerHTML = `<div class="loading-spinner">${t.streamTruncated}</div>`;
                }
                scheduleFolderRetry(targetPath, pushHistory, !!grid);
                return;
            }

            noteFetchFailure();
            if (!cached) {
                // Offline fallback: paint the last known content of this folder
                // from the session cache while the retry loop reconnects.
                const stale = getCachedFolder(targetPath);
                if (stale && grid) {
                    renderCachedFolder(stale, false, btnNavBack);
                    setLiveStatus(t.offlineCached);
                }
            }
            scheduleFolderRetry(targetPath, pushHistory, !!cached);
        }
    }

    /** Honest problem card: the phone answered with an error for this folder. */
    /** Full-width card for a device blocked mid-session (Task 6.4): no retry
     *  button — unblocking happens on the phone, then the guest refreshes. */
    function blockedDeviceCardHtml() {
        return `<div class="perm-warning-card perm-warning-solo" role="alert" style="border-color: rgba(255,69,58,.45);">
            <div class="perm-warning-icon" style="color:#ff453a;">
                <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="12" r="10"/><line x1="4.93" y1="4.93" x2="19.07" y2="19.07"/></svg>
            </div>
            <div class="perm-warning-text">
                <div class="perm-warning-title" style="color:#ff453a;">${escapeHtml(t.deviceBlocked)}</div>
            </div>
        </div>`;
    }

    function folderProblemCardHtml(status, detail) {
        const safeDetail = detail ? escapeHtml(String(detail)) : '';
        return `<div class="perm-warning-card perm-warning-solo">
            <div class="perm-warning-icon">
                <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="12" r="10"/><line x1="12" y1="8" x2="12" y2="12"/><line x1="12" y1="16" x2="12.01" y2="16"/></svg>
            </div>
            <div class="perm-warning-text">
                <div class="perm-warning-title">${escapeHtml(t.serverErrorTitle)}</div>
                <div class="perm-warning-body">${escapeHtml(t.serverErrorBody(status, safeDetail))}</div>
            </div>
            <button id="btn-folder-retry" class="perm-retry-btn">${escapeHtml(t.retryNow)}</button>
        </div>`;
    }

    function wireRetryButton(targetPath, pushHistory) {
        const btn = document.getElementById('btn-folder-retry');
        if (btn) {
            btn.addEventListener('click', () => loadFolder(targetPath, pushHistory, true));
        }
    }

    /**
     * Silent self-healing: a failed folder load retries with growing backoff and
     * never asks the user to click anything — the view recovers on its own as soon
     * as the phone is reachable again.
     */
    function scheduleFolderRetry(targetPath, pushHistory, keepGrid = false) {
        folderRetryAttempt++;
        const grid = document.getElementById('grid');
        const painted = grid && grid.querySelector('.item-card');
        if (grid && !keepGrid && !painted) {
            grid.innerHTML = `<div class="loading-spinner">${t.reconnectingAttempt(folderRetryAttempt)}</div>`;
        } else {
            setLiveStatus(t.reconnectingAttempt(folderRetryAttempt));
        }
        const delay = Math.min(6000, 700 * folderRetryAttempt);
        folderRetryTimer = setTimeout(() => {
            folderRetryTimer = null;
            loadFolder(targetPath, pushHistory, true);
        }, delay);
    }

    // ==============================
    // Session resilience: folder cache + heartbeat + resume
    // ==============================

    // LRU folder cache: browsed folders survive interruptions so the guest can
    // keep working with what was already loaded — nothing resets, nothing reloads.
    const FOLDER_CACHE_LIMIT = 30;
    const ROOT_CACHE_KEY = '@root';
    const folderCache = new Map();

    function folderCacheKey(path) {
        return path || ROOT_CACHE_KEY;
    }

    function storeFolderCache(path, header, items) {
        try {
            const key = folderCacheKey(path);
            folderCache.delete(key);
            folderCache.set(key, { header, items, at: Date.now() });
            while (folderCache.size > FOLDER_CACHE_LIMIT) {
                const oldest = folderCache.keys().next().value;
                folderCache.delete(oldest);
            }
        } catch (err) { /* cache is best-effort */ }
    }

    function getCachedFolder(path) {
        return folderCache.get(folderCacheKey(path)) || null;
    }

    function renderCachedFolder(cached, pushHistory, btnNavBack) {
        currentPath = cached.header.currentPath;
        currentFolderData = cached.header;
        permissionLimitedFlag = !!cached.header.permissionLimited;
        currentFolderItems = cached.items;
        if (btnNavBack) btnNavBack.classList.toggle('hidden', !cached.header.parentPath);
        if (pushHistory) {
            const stateObj = { folderPath: cached.header.currentPath, isRoot: !cached.header.parentPath };
            const displayUrl = cached.header.currentPath ? `?dir=${encodeURIComponent(cached.header.currentPath)}` : window.location.pathname;
            window.history.pushState(stateObj, '', displayUrl);
        }
        updateBreadcrumbs(cached.header.currentPath);
        renderGrid();
    }

    // Heartbeat: a tiny probe every few seconds notices interruptions long
    // before the user does. Recovery is automatic — cached folders stay,
    // the open player resumes, and nothing reloads.
    let heartbeatTimer = null;
    let heartbeatFailures = 0;
    let offlineMode = false;

    function startHeartbeat() {
        ensureReconnectBanner();
        if (heartbeatTimer) clearInterval(heartbeatTimer);
        heartbeatTimer = setInterval(heartbeatTick, 4000);
        window.addEventListener('online', () => heartbeatTick());
        window.addEventListener('offline', () => {
            heartbeatFailures = 99;
            setOnline(false);
        });
        heartbeatTick();
    }

    async function heartbeatTick() {
        const controller = new AbortController();
        const timeout = setTimeout(() => controller.abort(), 5000);
        try {
            const res = await fetch('/api/server-info', { signal: controller.signal, cache: 'no-store' });
            clearTimeout(timeout);
            if (!res.ok) throw new Error('status ' + res.status);
            heartbeatFailures = 0;
            applyUploadState(await res.json().catch(() => ({})));
            if (offlineMode) {
                setOnline(true);
                // Seamlessly restore what the user had open — the current folder
                // revalidates over its cached paint and the player keeps rolling.
                loadFolder(currentPath || null, false, false);
                if (artPlayerInstance && !artPlayerInstance.paused) {
                    try { artPlayerInstance.play(); } catch (err) { /* autoplay policy */ }
                }
            }
        } catch (err) {
            clearTimeout(timeout);
            heartbeatFailures++;
            if (heartbeatFailures >= 2 && !offlineMode) setOnline(false);
        }
    }

    function noteFetchFailure() {
        heartbeatFailures++;
        if (heartbeatFailures === 1 && !offlineMode) setReconnectingBadge();
        if (heartbeatFailures >= 2 && !offlineMode) setOnline(false);
    }

    /** Yellow state: the link started failing but we are still retrying. */
    function setReconnectingBadge() {
        const connBadge = document.getElementById('conn-badge');
        if (connBadge) {
            connBadge.className = 'connection-badge connection-reconnecting';
            const text = connBadge.querySelector('.conn-text') || connBadge;
            text.textContent = t.reconnectingBadge;
        }
    }

    function setOnline(online) {
        const nextOffline = !online;
        if (nextOffline === offlineMode) return;
        offlineMode = nextOffline;
        const banner = document.getElementById('reconnect-banner');
        const connBadge = document.getElementById('conn-badge');
        if (banner) banner.classList.toggle('visible', offlineMode);
        if (connBadge && offlineMode) {
            connBadge.className = 'connection-badge connection-offline';
            const text = connBadge.querySelector('.conn-text') || connBadge;
            text.textContent = t.offlineBadge;
        }
        if (!offlineMode && connBadge) {
            loadServerInfo(); // restores the green badge + real mode label
        }
    }

    function ensureReconnectBanner() {
        if (document.getElementById('reconnect-banner')) return;
        const banner = document.createElement('div');
        banner.id = 'reconnect-banner';
        // The chrome styling hangs off the class, not the id.
        banner.className = 'reconnect-banner';
        banner.innerHTML = `<span class="reconnect-dot"></span><span>${t.reconnectingNow}</span>`;
        document.body.appendChild(banner);
    }

    // Playback resume memory: per-file position kept in localStorage, restored
    // silently when the same video opens again (new tab, refresh or reconnect).
    const RESUME_KEY = 'airslice_resume_v1';
    let resumeSaveAt = 0;

    function readResumeMap() {
        try {
            return JSON.parse(localStorage.getItem(RESUME_KEY) || '{}');
        } catch (err) {
            return {};
        }
    }

    function saveResumePosition(path, seconds, duration) {
        if (!path || !seconds || seconds < 5) return;
        if (duration && seconds > duration - 15) {
            clearResumePosition(path);
            return;
        }
        const now = Date.now();
        if (now - resumeSaveAt < 4000) return;
        resumeSaveAt = now;
        try {
            const map = readResumeMap();
            map[path] = { t: Math.floor(seconds), d: duration ? Math.floor(duration) : 0, at: now };
            const entries = Object.entries(map);
            if (entries.length > 60) {
                entries.sort((a, b) => a[1].at - b[1].at)
                    .slice(0, entries.length - 40)
                    .forEach(([k]) => delete map[k]);
            }
            localStorage.setItem(RESUME_KEY, JSON.stringify(map));
        } catch (err) { /* storage full */ }
    }

    function getResumePosition(path) {
        if (!path) return 0;
        const entry = readResumeMap()[path];
        return entry && entry.t ? entry.t : 0;
    }

    function clearResumePosition(path) {
        try {
            const map = readResumeMap();
            delete map[path];
            localStorage.setItem(RESUME_KEY, JSON.stringify(map));
        } catch (err) { /* storage full */ }
    }

    // ==============================
    // Right-click / long-press context menu
    // ==============================

    const CTX_TEXTS = {
        en: {
            open: 'Open', play: 'Play', pause: 'Pause', copyLink: 'Copy direct link',
            copyPath: 'Copy path', download: 'Download', downloadZip: 'Download as ZIP',
            refreshView: 'Refresh this view', selectAll: 'Select all', clearSelection: 'Clear selection',
            back10: 'Back 10 seconds', fwd10: 'Forward 10 seconds', speed: 'Playback speed',
            speedNormal: 'Normal', loop: 'Loop playback', loopOn: 'Loop on', loopOff: 'Loop off',
            pip: 'Picture-in-picture', screenshot: 'Save screenshot', copyStream: 'Copy stream link',
            speedSet: 'Speed set to', loopSetOn: 'Loop enabled', loopSetOff: 'Loop disabled',
            pipUnavailable: 'Picture-in-picture is unavailable here',
            copied: 'Copied to clipboard', copyFailed: 'Could not copy'
        },
        ar: {
            open: 'فتح', play: 'تشغيل', pause: 'إيقاف مؤقت', copyLink: 'نسخ الرابط المباشر',
            copyPath: 'نسخ المسار', download: 'تنزيل', downloadZip: 'تنزيل كملف مضغوط',
            refreshView: 'تحديث هذا العرض', selectAll: 'تحديد الكل', clearSelection: 'إلغاء التحديد',
            back10: 'الرجوع 10 ثوانٍ', fwd10: 'التقدم 10 ثوانٍ', speed: 'سرعة التشغيل',
            speedNormal: 'عادي', loop: 'تكرار التشغيل', loopOn: 'تشغيل التكرار', loopOff: 'إيقاف التكرار',
            pip: 'صورة داخل صورة', screenshot: 'حفظ لقطة شاشة', copyStream: 'نسخ رابط البث',
            speedSet: 'تم ضبط السرعة إلى', loopSetOn: 'تم تشغيل التكرار', loopSetOff: 'تم إيقاف التكرار',
            pipUnavailable: 'الصورة داخل الصورة غير متاحة هنا',
            copied: 'تم النسخ إلى الحافظة', copyFailed: 'تعذّر النسخ'
        }
    };

    function ctxT(key) {
        const pack = CTX_TEXTS[currentLang === 'ar' ? 'ar' : 'en'];
        return pack[key] || CTX_TEXTS.en[key] || key;
    }

    const CTX_ICONS = {
        open: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M14 4h6v6"/><path d="M20 4l-8 8"/><path d="M18 13v5a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2h5"/></svg>',
        play: '<svg viewBox="0 0 24 24" fill="currentColor"><path d="M8 5.14v14l11-7-11-7z"/></svg>',
        pause: '<svg viewBox="0 0 24 24" fill="currentColor"><rect x="6" y="5" width="4" height="14" rx="1"/><rect x="14" y="5" width="4" height="14" rx="1"/></svg>',
        link: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M10 13a5 5 0 0 0 7.07 0l3-3a5 5 0 0 0-7.07-7.07L11.5 4.5"/><path d="M14 11a5 5 0 0 0-7.07 0l-3 3a5 5 0 0 0 7.07 7.07l1.5-1.5"/></svg>',
        download: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M12 4v11"/><path d="M7 11l5 5 5-5"/><path d="M4 20h16"/></svg>',
        refresh: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M20 11a8 8 0 1 0-2.34 6.06"/><path d="M20 4v7h-7"/></svg>',
        select: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><rect x="4" y="4" width="16" height="16" rx="3"/><path d="M8.5 12.2l2.4 2.4 4.6-5"/></svg>',
        clear: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><rect x="4" y="4" width="16" height="16" rx="3"/><path d="M9 9l6 6M15 9l-6 6"/></svg>',
        back10: '<svg viewBox="0 0 24 24" fill="currentColor"><path d="M11 12l9-7v14l-9-7z"/><path d="M2 12l8-6v12l-8-6z"/></svg>',
        fwd10: '<svg viewBox="0 0 24 24" fill="currentColor"><path d="M13 12L4 5v14l9-7z"/><path d="M22 12l-8-6v12l8-6z"/></svg>',
        speed: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M4 14a8 8 0 1 1 16 0"/><path d="M12 14l4-4"/></svg>',
        loop: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M17 2l4 4-4 4"/><path d="M3 11v-1a4 4 0 0 1 4-4h14"/><path d="M7 22l-4-4 4-4"/><path d="M21 13v1a4 4 0 0 1-4 4H3"/></svg>',
        pip: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><rect x="3" y="5" width="18" height="14" rx="2"/><rect x="12" y="12" width="7" height="5" rx="1" fill="currentColor" stroke="none"/></svg>',
        camera: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M4 8h3l2-3h6l2 3h3a1 1 0 0 1 1 1v10a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1V9a1 1 0 0 1 1-1z"/><circle cx="12" cy="13" r="3.5"/></svg>',
        check: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"><path d="M5 12.5l4.5 4.5L19 7"/></svg>',
        caret: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M9 6l6 6-6 6"/></svg>'
    };

    let ctxRoot = null;
    let ctxSubmenu = null;
    let ctxSuppressClickUntil = 0;
    let ctxLongPressTimer = null;
    let ctxLongPressStart = null;

    function ensureCtxRoot() {
        if (!ctxRoot) {
            ctxRoot = document.createElement('div');
            ctxRoot.id = 'ctx-menu';
            ctxRoot.className = 'ctx-menu hidden';
            ctxRoot.setAttribute('role', 'menu');
            document.body.appendChild(ctxRoot);
        }
        return ctxRoot;
    }

    function closeCtxSubmenu() {
        if (ctxSubmenu && ctxSubmenu.parentNode) ctxSubmenu.parentNode.removeChild(ctxSubmenu);
        ctxSubmenu = null;
    }

    function closeCtxMenu() {
        if (!ctxRoot || ctxRoot.classList.contains('hidden')) return;
        closeCtxSubmenu();
        ctxRoot.classList.add('hidden');
        ctxRoot.innerHTML = '';
    }

    function buildCtxButton(def) {
        const btn = document.createElement('button');
        btn.type = 'button';
        btn.className = 'ctx-item' + (def.danger ? ' ctx-danger' : '') + (def.disabled ? ' ctx-disabled' : '');
        btn.setAttribute('role', 'menuitem');
        btn.innerHTML =
            '<span class="ctx-icon">' + (def.icon || '') + '</span>' +
            '<span class="ctx-label">' + escapeHtml(def.label) + '</span>' +
            (def.checked ? '<span class="ctx-check">' + CTX_ICONS.check + '</span>' : '') +
            (def.children ? '<span class="ctx-caret">' + CTX_ICONS.caret + '</span>' : '');
        if (def.disabled) return btn;
        if (def.children) {
            btn.addEventListener('mouseenter', () => openCtxSubmenu(btn, def.children));
            btn.addEventListener('focus', () => openCtxSubmenu(btn, def.children));
            btn.addEventListener('click', (e) => { e.stopPropagation(); openCtxSubmenu(btn, def.children); });
        } else {
            btn.addEventListener('mouseenter', closeCtxSubmenu);
            btn.addEventListener('click', (e) => {
                e.stopPropagation();
                closeCtxMenu();
                if (def.action) def.action();
            });
        }
        return btn;
    }

    function openCtxSubmenu(anchor, children) {
        closeCtxSubmenu();
        const root = ensureCtxRoot();
        if (root.classList.contains('hidden')) return;
        const sub = document.createElement('div');
        sub.className = 'ctx-menu ctx-submenu';
        sub.setAttribute('role', 'menu');
        children.forEach((def) => sub.appendChild(buildCtxButton(def)));
        root.appendChild(sub);
        ctxSubmenu = sub;

        sub.style.visibility = 'hidden';
        requestAnimationFrame(() => {
            if (ctxSubmenu !== sub || !sub.parentNode) return;
            const rootRect = root.getBoundingClientRect();
            const anchorRect = anchor.getBoundingClientRect();
            const subRect = sub.getBoundingClientRect();
            let left = anchorRect.right - rootRect.left + 6;
            if (rootRect.left + left + subRect.width > window.innerWidth - 12) {
                left = anchorRect.left - rootRect.left - subRect.width - 6;
            }
            let top = anchorRect.top - rootRect.top - 8;
            const maxTop = window.innerHeight - 12 - rootRect.top - subRect.height;
            if (top > maxTop) top = maxTop;
            if (top < 8) top = 8;
            sub.style.left = left + 'px';
            sub.style.top = top + 'px';
            sub.style.visibility = 'visible';
        });
    }

    function openCtxMenu(x, y, groups) {
        const root = ensureCtxRoot();
        closeCtxSubmenu();
        root.innerHTML = '';
        groups.forEach((group) => {
            const defs = (group.items || []).filter((def) => !def.hidden);
            if (defs.length === 0) return;
            if (root.childNodes.length > 0) {
                const sep = document.createElement('div');
                sep.className = 'ctx-sep';
                root.appendChild(sep);
            }
            defs.forEach((def) => root.appendChild(buildCtxButton(def)));
        });
        root.classList.remove('hidden');
        root.style.animation = 'none';
        void root.offsetWidth;
        root.style.animation = '';
        root.style.visibility = 'hidden';
        const rect = root.getBoundingClientRect();
        let left = Math.min(x, window.innerWidth - rect.width - 12);
        let top = Math.min(y, window.innerHeight - rect.height - 12);
        root.style.left = Math.max(12, left) + 'px';
        root.style.top = Math.max(12, top) + 'px';
        root.style.visibility = 'visible';
    }

    function fallbackCopyCtxText(text) {
        const ta = document.createElement('textarea');
        ta.value = text;
        ta.setAttribute('readonly', '');
        ta.style.position = 'fixed';
        ta.style.opacity = '0';
        document.body.appendChild(ta);
        ta.select();
        let ok = false;
        try { ok = document.execCommand('copy'); } catch (err) { ok = false; }
        document.body.removeChild(ta);
        showInfoToast(ok ? ctxT('copied') : ctxT('copyFailed'));
    }

    function copyCtxText(text) {
        if (navigator.clipboard && navigator.clipboard.writeText) {
            navigator.clipboard.writeText(text)
                .then(() => showInfoToast(ctxT('copied')))
                .catch(() => fallbackCopyCtxText(text));
        } else {
            fallbackCopyCtxText(text);
        }
    }

    function absoluteCtxUrl(path) {
        return window.location.origin + path;
    }

    function syncCtxCheckboxes() {
        document.querySelectorAll('#grid .item-card').forEach((card) => {
            const it = card.__ctxItem;
            const selected = !!(it && selectedItemsMap.has(it.path));
            card.classList.toggle('selected-card', selected);
            const cb = card.querySelector('.card-checkbox');
            if (cb) cb.checked = selected;
        });
    }

    function selectAllCtx() {
        (currentFolderItems || []).forEach((it) => selectedItemsMap.set(it.path, it));
        syncCtxCheckboxes();
        updateBatchBar();
    }

    function clearSelectionCtx() {
        selectedItemsMap.clear();
        syncCtxCheckboxes();
        updateBatchBar();
    }

    function openItemCtxMenu(x, y, item) {
        if (item.isDirectory) {
            openCtxMenu(x, y, [
                { items: [{ label: ctxT('open'), icon: CTX_ICONS.open, action: () => loadFolder(item.path) }] },
                { items: [
                    { label: ctxT('copyPath'), icon: CTX_ICONS.link, action: () => copyCtxText(item.path) },
                    { label: ctxT('copyLink'), icon: CTX_ICONS.link, action: () => copyCtxText(absoluteCtxUrl('/?dir=' + encodeURIComponent(item.path))) },
                    { label: ctxT('downloadZip'), icon: CTX_ICONS.download, action: () => { window.location.href = '/download-zip?paths=' + encodeURIComponent(item.path); } },
                    { label: ctxT('refreshView'), icon: CTX_ICONS.refresh, action: () => refreshCurrentView() }
                ]}
            ]);
        } else {
            openCtxMenu(x, y, [
                { items: [{ label: ctxT('open'), icon: CTX_ICONS.open, action: () => openFilePreviewModal(item) }] },
                { items: [
                    { label: ctxT('copyLink'), icon: CTX_ICONS.link, action: () => copyCtxText(absoluteCtxUrl('/api/view?path=' + encodeURIComponent(item.path))) },
                    { label: ctxT('copyPath'), icon: CTX_ICONS.link, action: () => copyCtxText(item.path) },
                    { label: ctxT('download'), icon: CTX_ICONS.download, action: () => window.open('/api/download?path=' + encodeURIComponent(item.path), '_blank') }
                ]}
            ]);
        }
    }

    function openViewCtxMenu(x, y) {
        const canSelectAll = (currentFolderItems || []).length > 0 && !activeSearch;
        openCtxMenu(x, y, [
            { items: [
                { label: ctxT('refreshView'), icon: CTX_ICONS.refresh, action: () => refreshCurrentView() },
                { label: ctxT('selectAll'), icon: CTX_ICONS.select, disabled: !canSelectAll, action: selectAllCtx },
                { label: ctxT('clearSelection'), icon: CTX_ICONS.clear, disabled: selectedItemsMap.size === 0, action: clearSelectionCtx }
            ]}
        ]);
    }

    function openPlayerCtxMenu(x, y) {
        const art = artPlayerInstance;
        if (!art) return;
        const safe = (fn) => () => { try { fn(); } catch (err) { console.log('Context action failed:', err); } };
        let isPlaying = true;
        try { isPlaying = !!(art.video && !art.video.paused); } catch (err) { isPlaying = true; }
        const seekBy = (delta) => safe(() => {
            const media = art.video;
            if (!media) return;
            const max = media.duration || 0;
            const next = Math.min(Math.max(0, (art.currentTime || 0) + delta), max || 1e9);
            art.currentTime = next;
        });
        const currentRate = (() => { try { return art.playbackRate || 1; } catch (err) { return 1; } })();
        const speedChildren = [0.5, 0.75, 1, 1.25, 1.5, 2].map((rate) => ({
            label: rate === 1 ? ctxT('speedNormal') + ' (1\u00d7)' : rate + '\u00d7',
            checked: Math.abs(currentRate - rate) < 0.01,
            action: safe(() => {
                art.playbackRate = rate;
                showInfoToast(ctxT('speedSet') + ' ' + rate + '\u00d7');
            })
        }));
        openCtxMenu(x, y, [
            { items: [
                { label: isPlaying ? ctxT('pause') : ctxT('play'), icon: isPlaying ? CTX_ICONS.pause : CTX_ICONS.play, action: safe(() => {
                    const media = art.video;
                    if (!media) return;
                    if (media.paused) art.play(); else art.pause();
                }) },
                { label: ctxT('back10'), icon: CTX_ICONS.back10, action: seekBy(-10) },
                { label: ctxT('fwd10'), icon: CTX_ICONS.fwd10, action: seekBy(10) }
            ]},
            { items: [
                { label: ctxT('speed'), icon: CTX_ICONS.speed, children: speedChildren },
                { label: ctxT('loop'), icon: CTX_ICONS.loop, children: [
                    { label: ctxT('loopOn'), action: safe(() => { art.video.loop = true; showInfoToast(ctxT('loopSetOn')); }) },
                    { label: ctxT('loopOff'), action: safe(() => { art.video.loop = false; showInfoToast(ctxT('loopSetOff')); }) }
                ]},
                { label: ctxT('pip'), icon: CTX_ICONS.pip, action: safe(() => {
                    const media = art.video;
                    if (!media || !media.requestPictureInPicture) { showInfoToast(ctxT('pipUnavailable')); return; }
                    if (document.pictureInPictureElement) {
                        document.exitPictureInPicture();
                    } else {
                        media.requestPictureInPicture().catch(() => {});
                    }
                })},
                { label: ctxT('screenshot'), icon: CTX_ICONS.camera, action: safe(() => { art.screenshot(); }) }
            ]},
            { items: [
                { label: ctxT('copyStream'), icon: CTX_ICONS.link, action: safe(() => {
                    copyCtxText(new URL(art.option.url, window.location.href).href);
                }) },
                { label: ctxT('download'), icon: CTX_ICONS.download, action: safe(() => {
                    window.open(art.option.url, '_blank');
                }) }
            ]}
        ]);
    }

    function initCtxMenu() {
        document.addEventListener('contextmenu', (e) => {
            const target = e.target;
            if (ctxRoot && !ctxRoot.classList.contains('hidden')) {
                if (ctxRoot.contains(target)) { e.preventDefault(); return; }
                closeCtxMenu();
            }
            if (target.closest('input, textarea, [contenteditable="true"]')) return;
            if (Date.now() < ctxSuppressClickUntil) { e.preventDefault(); return; }

            const playerZone = target.closest('#lb-artplayer-container');
            if (playerZone && artPlayerInstance) {
                e.preventDefault();
                openPlayerCtxMenu(e.clientX, e.clientY);
                return;
            }

            const card = target.closest('.item-card');
            if (card && card.__ctxItem) {
                e.preventDefault();
                openItemCtxMenu(e.clientX, e.clientY, card.__ctxItem);
                return;
            }

            if (target.closest('#grid')) {
                e.preventDefault();
                openViewCtxMenu(e.clientX, e.clientY);
            }
        });

        document.addEventListener('click', (e) => {
            if (Date.now() < ctxSuppressClickUntil && ctxRoot && !ctxRoot.contains(e.target)) {
                e.stopPropagation();
                e.preventDefault();
                return;
            }
            closeCtxMenu();
        }, true);

        document.addEventListener('keydown', (e) => {
            if (e.key === 'Escape' && ctxRoot && !ctxRoot.classList.contains('hidden')) {
                e.preventDefault();
                e.stopPropagation();
                closeCtxMenu();
            }
        }, true);

        window.addEventListener('scroll', () => closeCtxMenu(), true);
        window.addEventListener('resize', closeCtxMenu);
        window.addEventListener('blur', closeCtxMenu);

        // Mobile parity: long-press opens the same menu as right-click
        document.addEventListener('touchstart', (e) => {
            const touch = e.touches && e.touches[0];
            if (!touch) return;
            const target = touch.target;
            if (target.closest('input, textarea, [contenteditable="true"]')) return;
            const playerZone = target.closest('#lb-artplayer-container');
            const card = target.closest('.item-card');
            const eligible = (playerZone && artPlayerInstance) || (card && card.__ctxItem);
            if (!eligible) return;
            ctxLongPressStart = { x: touch.clientX, y: touch.clientY };
            clearTimeout(ctxLongPressTimer);
            ctxLongPressTimer = setTimeout(() => {
                ctxLongPressTimer = null;
                ctxSuppressClickUntil = Date.now() + 900;
                if (navigator.vibrate) { try { navigator.vibrate(12); } catch (err) { /* no haptics */ } }
                if (playerZone && artPlayerInstance) {
                    openPlayerCtxMenu(ctxLongPressStart.x, ctxLongPressStart.y);
                } else if (card && card.__ctxItem) {
                    openItemCtxMenu(ctxLongPressStart.x, ctxLongPressStart.y, card.__ctxItem);
                }
            }, 550);
        }, { passive: true });

        const cancelCtxLongPress = () => {
            clearTimeout(ctxLongPressTimer);
            ctxLongPressTimer = null;
        };
        document.addEventListener('touchmove', (e) => {
            if (!ctxLongPressTimer || !ctxLongPressStart) return;
            const touch = e.touches && e.touches[0];
            if (!touch) { cancelCtxLongPress(); return; }
            const dx = touch.clientX - ctxLongPressStart.x;
            const dy = touch.clientY - ctxLongPressStart.y;
            if ((dx * dx) + (dy * dy) > 144) cancelCtxLongPress();
        }, { passive: true });
        document.addEventListener('touchend', cancelCtxLongPress, { passive: true });
        document.addEventListener('touchcancel', cancelCtxLongPress, { passive: true });
    }

    initCtxMenu();

    // ==============================
    // Recursive streamed search (Windows-style live results)
    // ==============================

    function filterLabel(type) {
        return { video: t.filterVideos, photo: t.filterPhotos, audio: t.filterAudio }[type] || '';
    }

    function searchSuffixLabel(query, type) {
        if (query) return ` "${query}"`;
        if (type) return ` ${filterLabel(type)}`;
        return '';
    }

    async function startStreamedSearch({ query, type }) {
        selectedItemsMap.clear();
        updateBatchBar();
        abortActiveStream();
        activeSearch = { query: query || '', type: type || null };

        activeStreamController = new AbortController();
        const signal = activeStreamController.signal;

        const grid = document.getElementById('grid');
        const itemCount = document.getElementById('item-count');
        const modal = document.getElementById('login-modal');
        const btnNavBack = document.getElementById('btn-nav-back');

        const scopeSuffix = searchSuffixLabel(query, type);
        if (grid) {
            grid.innerHTML = `<div class="loading-spinner">${t.searchingLive}${scopeSuffix}…</div>`;
        }
        if (itemCount) itemCount.innerText = t.itemsBadge(0);
        if (btnNavBack) btnNavBack.classList.remove('hidden');
        setLiveStatus(`${t.searchingLive}${scopeSuffix}…`);

        const params = new URLSearchParams();
        if (query) params.set('q', query);
        if (type) params.set('type', type);
        if (currentPath) params.set('path', currentPath);

        const streamedItems = [];

        try {
            const res = await fetch('/api/search?' + params.toString(), { signal });

            if (res.status === 401) {
                if (modal) modal.classList.remove('hidden');
                return;
            }
            if (!res.ok) throw new Error(`HTTP ${res.status}`);

            let basePath = currentPath || '';

            await consumeNdjsonStream(res, {
                onHeader(header) {
                    basePath = header.basePath || '';
                    updateSearchBreadcrumbs(query, type);
                    if (grid) grid.innerHTML = '';
                },
                onItem(item) {
                    streamedItems.push(item);
                    appendItemCard(item, { searchMode: true, basePath });
                    if (itemCount) itemCount.innerText = t.itemsBadge(streamedItems.length);
                    setLiveStatus(`${t.searchingLive}${scopeSuffix} · ${streamedItems.length}`);
                },
                onDone() {
                    setLiveStatus(null);
                    if (grid && streamedItems.length === 0) {
                        const emptyText = query
                            ? t.searchNoMatches(escapeHtml(query))
                            : t.filterNoMatches(escapeHtml(filterLabel(type)));
                        grid.innerHTML = `<div class="loading-spinner">${emptyText}</div>`;
                    }
                }
            });

        } catch (err) {
            if (err.name === 'AbortError') return;
            // One silent self-healing retry; search hiccups recover on their own
            if (grid) {
                grid.innerHTML = `<div class="loading-spinner">${t.reconnectingAttempt(1)}</div>`;
            }
            folderRetryTimer = setTimeout(() => {
                folderRetryTimer = null;
                if (activeSearch) startStreamedSearch({ query, type });
            }, 1500);
        }
    }

    function refreshCurrentView() {
        if (activeSearch) {
            startStreamedSearch(activeSearch);
        } else {
            loadFolder(currentPath);
        }
    }

    function setLiveStatus(text) {
        const el = document.getElementById('live-status');
        if (!el) return;
        if (text) {
            el.innerText = text;
            el.classList.remove('hidden');
        } else {
            el.classList.add('hidden');
            el.innerText = '';
        }
    }

    function setFilterPill(filter) {
        currentMediaFilter = filter;
        document.querySelectorAll('#filter-pills .filter-pill').forEach((p) => {
            p.classList.toggle('active', (p.dataset.filter || 'all') === filter);
        });
    }

    function exitToFolder(targetPath) {
        const input = document.getElementById('search-input');
        if (input) input.value = '';
        searchQuery = '';
        const clearBtn = document.getElementById('search-clear');
        if (clearBtn) clearBtn.classList.add('hidden');
        setFilterPill('all');
        activeSearch = null;
        loadFolder(targetPath);
    }

    function appendItemCard(item, context) {
        const grid = document.getElementById('grid');
        if (!grid) return;
        if (grid.querySelector('.loading-spinner')) grid.innerHTML = '';
        grid.appendChild(buildItemCard(item, context));
    }

    /** Picks the honest explainer for a permission-limited listing. */
    function storageProblemCopy(header) {
        const diagnostic = (header && header.diagnostic) || '';
        const granted = !header || header.storageAccessGranted !== false;
        if (!granted) {
            return { title: t.storageLockedTitle, body: t.storageLockedBody };
        }
        if (diagnostic === 'scope_invalid') {
            return { title: t.scopeInvalidTitle, body: t.scopeInvalidBody };
        }
        if (diagnostic === 'scan_denied' || diagnostic === 'root_fallback' || diagnostic === 'unreachable') {
            return { title: t.scanBlockedTitle, body: t.scanBlockedBody };
        }
        return { title: t.permLimitedTitle, body: t.permLimitedBody };
    }

    /** Host state rows shared by both explainer panels: which phone answered,
     *  what it self-reports and — with scoped sharing — exactly which shared
     *  folders it could and could not resolve, probe by probe. */
    function diagnosticRowsHtml() {
        const h = currentFolderData || {};
        const rows = [
            [t.diagHost, h.deviceName || 'Android'],
            [t.diagScan, h.hostScanHealthy === false ? t.diagBroken : t.diagOk],
            [t.diagAccess, h.storageAccessGranted === false ? t.diagNotGranted : t.diagGranted],
            [t.diagShared, h.sharedFolderCount > 0 ? t.diagCount(h.sharedFolderCount) : t.diagNone],
            [t.diagFolder, h.currentPath || '/'],
            [t.diagCode, h.diagnostic || '-'],
        ];
        const probeLabels = {
            ok: t.probeOk,
            stat_only: t.probeStatOnly,
            denied: t.probeDenied,
            invalid: t.probeInvalid,
        };
        if (Array.isArray(h.sharedFolderProbes) && h.sharedFolderProbes.length > 0) {
            rows.push([t.probesTitle, '']);
            for (const p of h.sharedFolderProbes) {
                rows.push([p.path, probeLabels[p.probe] || p.probe || '-']);
            }
        }
        return rows.map(([k, v]) =>
            `<div class="diag-row"><span class="diag-key">${escapeHtml(String(k))}</span><span class="diag-val">${escapeHtml(String(v))}</span></div>`
        ).join('');
    }

    /** Explains a permission-limited listing instead of a bare "empty folder" wall. */
    function permissionLimitedCardHtml() {
        const copy = storageProblemCopy(currentFolderData);
        return `<div class="perm-warning-card perm-warning-solo">
            <div class="perm-warning-icon">
                <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M10.29 3.86L1.82 18a2 2 0 0 0 1.71 3h16.94a2 2 0 0 0 1.71-3L13.71 3.86a2 2 0 0 0-3.42 0z"/><line x1="12" y1="9" x2="12" y2="13"/><line x1="12" y1="17" x2="12.01" y2="17"/></svg>
            </div>
            <div class="perm-warning-text">
                <div class="perm-warning-title">${escapeHtml(copy.title)}</div>
                <div class="perm-warning-body">${escapeHtml(copy.body)}</div>
                <div class="diag-table">${diagnosticRowsHtml()}</div>
            </div>
            <button id="btn-folder-retry" class="perm-retry-btn">${escapeHtml(t.retryNow)}</button>
        </div>`;
    }

    /** Truthful diagnostic panel for an empty-but-healthy-looking listing.
     *  Shows which host answered and its self-reported scan state, so a phone
     *  whose scan is broken is visible instantly instead of a bare dead end. */
    function emptyListingDiagnosticHtml() {
        return `<div class="perm-warning-card perm-warning-solo">
            <div class="perm-warning-icon">
                <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><circle cx="11" cy="11" r="8"/><line x1="21" y1="21" x2="16.65" y2="16.65"/><line x1="11" y1="8" x2="11" y2="12"/><line x1="11" y1="15" x2="11.01" y2="15"/></svg>
            </div>
            <div class="perm-warning-text">
                <div class="perm-warning-title">${escapeHtml(t.emptyListingTitle)}</div>
                <div class="perm-warning-body">${escapeHtml(t.emptyListingBody)}</div>
                <div class="diag-table">${diagnosticRowsHtml()}</div>
            </div>
            <button id="btn-folder-retry" class="perm-retry-btn">${escapeHtml(t.retryNow)}</button>
        </div>`;
    }

    /** Truthful panel for a listing the phone sent but the wire cut short:
     *  the done record promised more items than the browser actually parsed. */
    function wireCutCardHtml() {
        const got = wireCutLast ? wireCutLast.got : 0;
        const want = wireCutLast ? wireCutLast.want : 0;
        const sent = wireCutLast && wireCutLast.sent != null ? wireCutLast.sent : null;
        const parseErrors = wireCutLast ? (wireCutLast.parseErrors || 0) : 0;
        const glueRecovered = wireCutLast ? (wireCutLast.glueRecovered || 0) : 0;
        const sample = wireCutLast && wireCutLast.sample ? wireCutLast.sample : '';
        const sampleLength = wireCutLast ? (wireCutLast.sampleLength || 0) : 0;
        // The done record separates four failures that used to look identical:
        // the phone sent nothing (host-side listing bug), the lines arrived but
        // were unreadable even after record salvage (separators stripped in
        // transit), the lines truly never arrived (a hard mid-stream cut), or
        // the phone itself skipped every item.
        let body;
        if (sent === 0) {
            body = t.wireCutHostSkipped(want);
        } else if (sent != null && parseErrors > 0) {
            body = t.wireCutMalformed(sent, got, parseErrors, sample, glueRecovered, sampleLength);
        } else if (sent != null && got < sent) {
            body = t.wireCutMidCut(sent, got, want);
        } else {
            body = t.wireCutBody(got, want);
        }
        return `<div class="perm-warning-card perm-warning-solo">
            <div class="perm-warning-icon">
                <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M10.29 3.86L1.82 18a2 2 0 0 0 1.71 3h16.94a2 2 0 0 0 1.71-3L13.71 3.86a2 2 0 0 0-3.42 0z"/><line x1="12" y1="9" x2="12" y2="13"/><line x1="12" y1="17" x2="12.01" y2="17"/></svg>
            </div>
            <div class="perm-warning-text">
                <div class="perm-warning-title">${escapeHtml(t.wireCutTitle)}</div>
                <div class="perm-warning-body">${escapeHtml(body)}</div>
            </div>
            <button id="btn-folder-retry" class="perm-retry-btn">${escapeHtml(t.retryNow)}</button>
        </div>`;
    }

    function renderGrid() {
        const grid = document.getElementById('grid');
        if (!grid) return;

        grid.innerHTML = '';
        setLiveStatus(null);
        lastPaintedFolderSig = folderSignature(currentFolderData, currentFolderItems);

        const data = currentFolderData || {};
        let itemsToRender = currentFolderItems || [];

        // The Folders pill narrows the plain listing locally; video/photo/audio pills
        // run streamed recursive searches instead of a local filter.
        if (currentMediaFilter === 'folder') {
            itemsToRender = itemsToRender.filter(item => item.isDirectory);
        }

        // Apply Client-Side Sorting (< 1ms zero-latency)
        itemsToRender = getSortedItems(itemsToRender);

        // Render Parent Folder Link if available (only unfiltered)
        if (data.parentPath && currentMediaFilter === 'all' && !searchQuery) {
            const parentCard = document.createElement('div');
            parentCard.className = 'item-card parent-card';
            parentCard.innerHTML = `
                <div class="thumb-wrapper">${fileIconSpan('folder')}</div>
                <div class="card-footer">
                    <div class="card-footer-text">
                        <div class="item-title">${escapeHtml(t.parentFolder)}</div>
                        <div class="item-sub">${escapeHtml(t.directory)}</div>
                    </div>
                </div>
            `;
            parentCard.addEventListener('click', () => loadFolder(data.parentPath));
            grid.appendChild(parentCard);
        }

        if (itemsToRender.length === 0) {
            if (searchQuery) {
                grid.innerHTML = `<div class="loading-spinner">${t.noMatchQuery(escapeHtml(searchQuery))}</div>`;
            } else if (permissionLimitedFlag) {
                grid.innerHTML = permissionLimitedCardHtml();
                wireRetryButton(currentPath, false);
            } else if (!data.parentPath) {
                // Root-level empty listing: never a bare dead end. A real phone's
                // storage root always has content, so this state carries the full
                // diagnostic panel plus an automatic self-heal rescan.
                grid.innerHTML = emptyListingDiagnosticHtml();
                wireRetryButton(currentPath, false);
                scheduleFolderRetry(currentPath || null, false, !!grid);
            } else {
                grid.innerHTML = `<div class="loading-spinner">${t.emptyFolder}</div>`;
            }
            return;
        }

        // Partial-listing notice: scoped storage hides non-media files from us.
        if (permissionLimitedFlag && currentMediaFilter === 'all' && !searchQuery) {
            const copy = storageProblemCopy(currentFolderData);
            const notice = document.createElement('div');
            notice.className = 'perm-warning-card';
            notice.innerHTML = `
                <div class="perm-warning-icon">
                    <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M10.29 3.86L1.82 18a2 2 0 0 0 1.71 3h16.94a2 2 0 0 0 1.71-3L13.71 3.86a2 2 0 0 0-3.42 0z"/><line x1="12" y1="9" x2="12" y2="13"/><line x1="12" y1="17" x2="12.01" y2="17"/></svg>
                </div>
                <div class="perm-warning-text">
                    <div class="perm-warning-title">${escapeHtml(copy.title)}</div>
                    <div class="perm-warning-body">${escapeHtml(copy.body)}</div>
                </div>`;
            grid.appendChild(notice);
        }

        // Render Folder & File Items
        itemsToRender.forEach((item) => {
            grid.appendChild(buildItemCard(item, {}));
        });
    }

    /** Uppercase extension badge for file cards, mirroring the HIG design. */
    function getFileBadge(item) {
        if (item.isDirectory) return '';
        const dotIndex = (item.name || '').lastIndexOf('.');
        if (dotIndex <= 0) return '';
        const ext = item.name.slice(dotIndex + 1).toUpperCase();
        return ext ? ext.slice(0, 5) : '';
    }

    /** Relative date like the HIG prototype: Today, HH:MM / Yesterday / Nov 28, 2026 */
    function friendlyDate(lastModified, fallback) {
        const ms = Number(lastModified);
        if (!ms || !isFinite(ms)) return fallback || '';
        const d = new Date(ms);
        const now = new Date();
        const startOf = (x) => new Date(x.getFullYear(), x.getMonth(), x.getDate()).getTime();
        const days = Math.round((startOf(now) - startOf(d)) / 86400000);
        if (days === 0) {
            return `${t.todayLabel}, ${d.toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' })}`;
        }
        if (days === 1) return t.yesterdayLabel;
        return d.toLocaleDateString([], { month: 'short', day: 'numeric', year: 'numeric' });
    }

    function buildItemCard(item, context) {
        const card = document.createElement('div');
        const isSelected = selectedItemsMap.has(item.path);
        card.className = isSelected ? 'item-card selected-card' : 'item-card';
        // Exposed for the right-click / long-press context menu
        card.__ctxItem = item;

        const iconKind = getFileIconKind(item);
        const isMedia = item.isMediaImage || item.isMediaVideo || isMediaFileName(item.name, item.mimeType);

        let previewHtml = '';
        if (item.isDirectory) {
            previewHtml = fileIconSpan('folder');
        } else if (isMedia) {
            const thumbUrl = `/api/thumbnail?path=${encodeURIComponent(item.path)}`;
            previewHtml = `<img class="thumb-img" src="${thumbUrl}" loading="lazy" decoding="async" alt="${escapeHtml(item.name || 'thumb')}" onerror="this.replaceWith(thumbFallbackIcon('${iconKind}'))">`;
        } else {
            previewHtml = fileIconSpan(iconKind);
        }

        // Video play glyph overlay
        const playOverlayHtml = (item.isMediaVideo || (!item.isDirectory && isVideoName(item.name)))
            ? '<div class="thumb-play"><svg viewBox="0 0 24 24" fill="currentColor"><path d="M8 5.14v14l11-7-11-7z"/></svg></div>'
            : '';

        const badge = getFileBadge(item);
        const badgeHtml = badge ? `<span class="card-badge">${escapeHtml(badge)}</span>` : '';

        // Location line for streamed search results (Windows-like path context)
        let locationHtml = '';
        if (context.searchMode && context.basePath && item.dirPath) {
            let relativeDir = item.dirPath.startsWith(context.basePath)
                ? item.dirPath.slice(context.basePath.length)
                : item.dirPath;
            relativeDir = relativeDir.replace(/^\//, '').replace(/\/$/, '');
            if (relativeDir) {
                locationHtml = `<div class="item-location" title="${escapeHtml(relativeDir)}">${escapeHtml(relativeDir)}</div>`;
            }
        }

        // Dynamic Subtitle Based on Sort Selection (relative dates like the HIG mock)
        const whenText = friendlyDate(item.lastModified, item.formattedDate);
        let subtitleText = '';
        if (item.isDirectory) {
            subtitleText = currentSortBy === 'modified' ? t.modifiedOn(whenText) : t.folder;
        } else if (currentSortBy === 'modified') {
            subtitleText = `${item.formattedSize} • ${t.modifiedOn(whenText)}`;
        } else {
            subtitleText = `${item.formattedSize} • ${whenText}`;
        }

        const downloadTitle = item.isDirectory ? t.downloadFolderTooltip : t.downloadFile;
        // Selection checkbox lives with the download button in the footer action
        // group (revealed on hover, always visible while selected) — no more
        // floating check square on the thumbnail. Folder cards drop their inline
        // download button; the context menu and batch ZIP cover folders.
        const checkboxHtml = `<input type="checkbox" class="card-checkbox" ${isSelected ? 'checked' : ''} aria-label="Select item">`;
        const downloadHtml = item.isDirectory
            ? ''
            : `<a class="btn-card-download" href="/api/download?path=${encodeURIComponent(item.path)}" target="_blank" title="${escapeHtml(downloadTitle)}">${ICON_SVGS.download}</a>`;
        card.innerHTML = `
            <div class="thumb-wrapper">${previewHtml}${playOverlayHtml}${badgeHtml}</div>
            <div class="card-footer">
                <div class="card-footer-text">
                    <div class="item-title" title="${escapeHtml(item.name)}">${escapeHtml(item.name)}</div>
                    ${locationHtml}
                    <div class="item-sub">${escapeHtml(subtitleText)}</div>
                </div>
                <div class="card-actions">${checkboxHtml}${downloadHtml}</div>
            </div>
        `;

        // Checkbox Handler
        const checkbox = card.querySelector('.card-checkbox');
        if (checkbox) {
            checkbox.addEventListener('click', (e) => {
                e.stopPropagation();
                if (checkbox.checked) {
                    selectedItemsMap.set(item.path, item);
                    card.classList.add('selected-card');
                } else {
                    selectedItemsMap.delete(item.path);
                    card.classList.remove('selected-card');
                }
                updateBatchBar();
            });
        }

        // Card Click Handler
        card.addEventListener('click', () => {
            if (item.isDirectory) {
                loadFolder(item.path);
            } else {
                openFilePreviewModal(item);
            }
        });

        // Per-card download (files only): streams straight down
        const downloadBtn = card.querySelector('.btn-card-download');
        if (downloadBtn) {
            downloadBtn.addEventListener('click', (e) => {
                e.stopPropagation();
            });
        }

        return card;
    }

    function isVideoName(name) {
        return /\.(mp4|mkv|avi|mov|webm|3gp|ts|m4v)$/i.test(name || '');
    }

    function formatBytes(size) {
        if (!size || size <= 0) return '0 B';
        const units = ['B', 'KB', 'MB', 'GB', 'TB'];
        const i = Math.floor(Math.log(size) / Math.log(1024));
        return (size / Math.pow(1024, i)).toFixed(1) + ' ' + units[i];
    }

    function updateBreadcrumbs(fullPath, options = {}) {
        const container = document.getElementById('breadcrumbs');
        if (!container || !fullPath) return;

        container.innerHTML = '';

        const parts = fullPath.split('/').filter(p => p.length > 0);
        let accumulatedPath = '';

        // The storage root reads simply as "Internal" — "Storage Home /
        // Internal Storage" named the same thing twice. Deeper trails keep the
        // Storage Home crumb in front of the Internal level.
        const atStorageRoot = fullPath === '/storage/emulated/0';
        if (!atStorageRoot) {
            const homeCrumb = document.createElement('span');
            homeCrumb.className = 'crumb';
            homeCrumb.innerText = t.storageHome;
            homeCrumb.addEventListener('click', () => options.clickHandler ? options.clickHandler(null) : loadFolder(null));
            container.appendChild(homeCrumb);
        }

        parts.forEach((part, index) => {
            accumulatedPath += '/' + part;

            if (accumulatedPath === '/storage' || accumulatedPath === '/storage/emulated') {
                return;
            }

            const separator = document.createElement('span');
            separator.className = 'crumb-separator';
            separator.innerText = '/';
            container.appendChild(separator);

            const crumb = document.createElement('span');
            const isLast = (index === parts.length - 1);
            crumb.className = (isLast && !options.inactiveTail) ? 'crumb active' : 'crumb';

            let displayName = part;
            if (accumulatedPath === '/storage/emulated/0') {
                displayName = t.internalStorage;
            }

            crumb.innerText = displayName;

            const targetPath = accumulatedPath;
            if (!isLast || options.inactiveTail) {
                crumb.addEventListener('click', () => options.clickHandler ? options.clickHandler(targetPath) : loadFolder(targetPath));
            }

            container.appendChild(crumb);
        });
    }

    /** Search mode breadcrumbs: the folder trail stays clickable, the active crumb is the query. */
    function updateSearchBreadcrumbs(query, type) {
        updateBreadcrumbs(currentPath, { inactiveTail: true, clickHandler: exitToFolder });

        const container = document.getElementById('breadcrumbs');
        if (!container) return;

        const separator = document.createElement('span');
        separator.className = 'crumb-separator';
        separator.innerText = '/';
        container.appendChild(separator);

        const searchCrumb = document.createElement('span');
        searchCrumb.className = 'crumb active';
        searchCrumb.innerText = query ? `“${query}”` : filterLabel(type);
        container.appendChild(searchCrumb);
    }

    async function handlePinLogin() {
        const pinInput = document.getElementById('pin-input');
        const loginError = document.getElementById('login-error');
        if (!pinInput || !loginError) return;

        const pin = pinInput.value.trim();
        if (pin.length !== 4) {
            loginError.innerText = t.enter4DigitPin;
            return;
        }

        loginError.innerText = t.authenticating;

        try {
            const res = await fetch('/api/login', {
                method: 'POST',
                headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
                // client=web: the host's client-type gate reads the browser's
                // User-Agent first; the field only covers exotic agents.
                body: `pin=${encodeURIComponent(pin)}&client=web`
            });

            const data = await res.json();
            if (data.success) {
                loginError.innerText = '';
                pinInput.value = '';
                hasEverAuthenticated = true;
                const modal = document.getElementById('login-modal');
                if (modal) modal.classList.add('hidden');

                await loadServerInfo();
                await loadStorageStats();
                await loadFolder(currentPath);
            } else if (data.pending && data.requestId) {
                // One-tap sign-in: the host validates the PIN but wants an
                // explicit tap on the phone. Poll until approved or denied.
                loginError.innerText = t.waitingApproval;
                const approved = await pollConnectionApproval(data.requestId);
                if (approved) {
                    hasEverAuthenticated = true;
                    const modal = document.getElementById('login-modal');
                    if (modal) modal.classList.add('hidden');
                    loginError.innerText = '';
                    pinInput.value = '';
                    await loadServerInfo();
                    await loadStorageStats();
                    await loadFolder(currentPath);
                } else {
                    loginError.innerText = t.declined;
                    pinInput.value = '';
                    pinInput.focus();
                }
            } else {
                loginError.innerText = data.error && !/HTTP/i.test(data.error)
                    ? data.error
                    : t.invalidPin;
                pinInput.value = '';
                pinInput.focus();
            }
        } catch (err) {
            loginError.innerText = t.connectionError(err.message);
        }
    }

    /** Polls /auth/check-approval until the host approves or denies (≤3 min). */
    async function pollConnectionApproval(requestId) {
        for (let i = 0; i < 90; i++) {
            try {
                const res = await fetch('/auth/check-approval?requestId=' + encodeURIComponent(requestId));
                if (res.ok) {
                    const data = await res.json();
                    if (data.status === 'APPROVED') return true;
                    if (data.status === 'DENIED') return false;
                }
            } catch (err) { /* transient — keep waiting */ }
            await new Promise((resolve) => setTimeout(resolve, 2000));
        }
        return false;
    }

    function isAudioFile(item) {
        if (!item || !item.name) return false;
        const name = item.name.toLowerCase();
        const mime = (item.mimeType || '').toLowerCase();
        return mime.startsWith('audio/') ||
            name.endsWith('.mp3') || name.endsWith('.wav') ||
            name.endsWith('.m4a') || name.endsWith('.aac') ||
            name.endsWith('.flac') || name.endsWith('.ogg');
    }

    // Inline SVG icon set — stroke-based, inherits currentColor
    const ICON_SVGS = {
        folder: '<svg viewBox="0 0 24 24" fill="currentColor" stroke="none"><path d="M10 4H4c-1.1 0-2 .9-2 2v12c0 1.1.9 2 2 2h16c1.1 0 2-.9 2-2V8c0-1.1-.9-2-2-2h-8l-2-2z"/></svg>',
        video: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><polygon points="23 7 16 12 23 17 23 7"/><rect x="1" y="5" width="15" height="14" rx="2" ry="2"/></svg>',
        image: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><rect x="3" y="3" width="18" height="18" rx="2" ry="2"/><circle cx="8.5" cy="8.5" r="1.5"/><polyline points="21 15 16 10 5 21"/></svg>',
        audio: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M9 18V5l12-2v13"/><circle cx="6" cy="18" r="3"/><circle cx="18" cy="16" r="3"/></svg>',
        pdf: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z"/><polyline points="14 2 14 8 20 8"/><line x1="9" y1="15" x2="15" y2="15"/></svg>',
        archive: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><polyline points="21 8 21 21 3 21 3 8"/><rect x="1" y="3" width="22" height="5"/><line x1="10" y1="12" x2="14" y2="12"/></svg>',
        apk: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M21 16V8a2 2 0 0 0-1-1.73l-7-4a2 2 0 0 0-2 0l-7 4A2 2 0 0 0 3 8v8a2 2 0 0 0 1 1.73l7 4a2 2 0 0 0 2 0l7-4A2 2 0 0 0 21 16z"/><polyline points="3.27 6.96 12 12.01 20.73 6.96"/><line x1="12" y1="22.08" x2="12" y2="11"/></svg>',
        text: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z"/><polyline points="14 2 14 8 20 8"/><line x1="16" y1="13" x2="8" y2="13"/><line x1="16" y1="17" x2="8" y2="17"/></svg>',
        code: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><polyline points="16 18 22 12 16 6"/><polyline points="8 6 2 12 8 18"/></svg>',
        file: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z"/><polyline points="14 2 14 8 20 8"/></svg>',
        download: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"><polyline points="7 10 12 15 17 10"/><line x1="12" y1="15" x2="12" y2="3"/></svg>',
        upload: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"><path d="M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4"/><polyline points="17 8 12 3 7 8"/><line x1="12" y1="3" x2="12" y2="15"/></svg>',
        zip: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4"/><polyline points="7 10 12 15 17 10"/><line x1="12" y1="15" x2="12" y2="3"/></svg>',
        lock: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><rect x="3" y="11" width="18" height="11" rx="2"/><path d="M7 11V7a5 5 0 0 1 10 0v4"/></svg>',
        zap: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><polygon points="13 2 3 14 12 14 11 22 21 10 12 10 13 2"/></svg>'
    };

    function navIconSvg(kind) {
        return ICON_SVGS[kind] || '';
    }

    function thumbFallbackIcon(kind) {
        const template = document.createElement('template');
        template.innerHTML = fileIconSpan(kind);
        return template.content.firstElementChild;
    }
    window.thumbFallbackIcon = thumbFallbackIcon;

    function getFileIconKind(item) {
        if (item.isDirectory) return 'folder';
        if (item.isMediaImage) return 'image';
        if (item.isMediaVideo) return 'video';
        if (isAudioFile(item)) return 'audio';

        const name = item.name.toLowerCase();
        if (name.endsWith('.pdf')) return 'pdf';
        if (name.endsWith('.zip') || name.endsWith('.rar') || name.endsWith('.7z') || name.endsWith('.tar') || name.endsWith('.gz')) return 'archive';
        if (name.endsWith('.apk')) return 'apk';
        if (name.endsWith('.txt') || name.endsWith('.log') || name.endsWith('.md')) return 'text';
        if (name.endsWith('.json') || name.endsWith('.html') || name.endsWith('.css') || name.endsWith('.js') || name.endsWith('.kt') || name.endsWith('.java') || name.endsWith('.py')) return 'code';
        return 'file';
    }

    function fileIconSpan(kind) {
        const svg = ICON_SVGS[kind] || ICON_SVGS.file;
        return `<span class="icon-large icon-${kind}">${svg}</span>`;
    }

    function mediaFilterMatches(item, filter) {
        if (filter === 'folder') return !!item.isDirectory;
        if (item.isDirectory) return false;
        const name = (item.name || '').toLowerCase();
        if (filter === 'video') return !!item.isMediaVideo || /\.(mp4|mkv|avi|mov|webm|3gp|ts|m4v)$/.test(name);
        if (filter === 'photo') return !!item.isMediaImage || /\.(jpe?g|png|webp|gif|bmp|heic|heif|svg|tiff?|dng)$/.test(name);
        if (filter === 'audio') return isAudioFile(item);
        return true;
    }

    // ==========================================================================
    // --- Accessibility: dialog semantics, focus trap, focus restore ---
    // One delegated layer over every .modal-overlay: opening any modal
    // announces it as a dialog, traps Tab inside, and closing restores
    // focus to the invoker. No open/close call site needs to remember it.
    const modalOverlays = Array.from(document.querySelectorAll('.modal-overlay'));
    let lastFocusedBeforeModal = null;

    function focusablesIn(el) {
        return Array.from(el.querySelectorAll(
            'a[href], button:not([disabled]), input:not([disabled]):not([type="hidden"]), ' +
            'select:not([disabled]), textarea:not([disabled]), [tabindex]:not([tabindex="-1"])'
        )).filter(e => e.offsetWidth > 0 || e.offsetHeight > 0 || e.getClientRects().length > 0);
    }

    function focusFirstIn(el) {
        const target = el.querySelector('[data-autofocus]')
            || el.querySelector('input:not([disabled]):not([type="hidden"])')
            || focusablesIn(el).find(x => x.classList.contains('modal-card-close') || x.classList.contains('btn-lb-close'))
            || focusablesIn(el)[0];
        if (target) {
            try { target.focus(); } catch (_) {}
        } else {
            el.setAttribute('tabindex', '-1');
            try { el.focus(); } catch (_) {}
        }
    }

    if (modalOverlays.length && typeof MutationObserver === 'function') {
        const overlayObserver = new MutationObserver((mutations) => {
            for (const m of mutations) {
                if (m.attributeName !== 'class') continue;
                const el = m.target;
                if (el.classList.contains('hidden')) {
                    if (lastFocusedBeforeModal && document.contains(lastFocusedBeforeModal)) {
                        try { lastFocusedBeforeModal.focus(); } catch (_) {}
                    }
                    lastFocusedBeforeModal = null;
                } else {
                    el.setAttribute('role', 'dialog');
                    el.setAttribute('aria-modal', 'true');
                    lastFocusedBeforeModal = document.activeElement;
                    focusFirstIn(el);
                }
            }
        });
        modalOverlays.forEach(el => overlayObserver.observe(el, { attributes: true, attributeFilter: ['class'] }));

        // Keep Tab cycling inside the topmost open overlay.
        document.addEventListener('keydown', (e) => {
            if (e.key !== 'Tab') return;
            const open = modalOverlays.filter(el => !el.classList.contains('hidden'));
            if (!open.length) return;
            const el = open[open.length - 1];
            const f = focusablesIn(el);
            if (!f.length) { e.preventDefault(); return; }
            const first = f[0];
            const last = f[f.length - 1];
            if (!el.contains(document.activeElement)) {
                e.preventDefault();
                first.focus();
            } else if (e.shiftKey && document.activeElement === first) {
                e.preventDefault();
                last.focus();
            } else if (!e.shiftKey && document.activeElement === last) {
                e.preventDefault();
                first.focus();
            }
        }, true);
    }

    function escapeHtml(str) {
        if (!str) return '';
        return str.replace(/&/g, '&amp;')
            .replace(/</g, '&lt;')
            .replace(/>/g, '&gt;')
            .replace(/"/g, '&quot;')
            .replace(/'/g, '&#039;');
    }
})();
