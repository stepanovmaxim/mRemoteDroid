/*
   Android JNI Client Layer

   Copyright 2013 Thincast Technologies GmbH, Author: Martin Fleisz

   This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0.
   If a copy of the MPL was not distributed with this file, You can obtain one at
   http://mozilla.org/MPL/2.0/.
*/

#ifndef FREERDP_CLIENT_ANDROID_FREERDP_H
#define FREERDP_CLIENT_ANDROID_FREERDP_H

#include <jni.h>

#include <winpr/crt.h>
#include <winpr/clipboard.h>

#include <freerdp/freerdp.h>
#include <freerdp/client/cliprdr.h>
#include <freerdp/client/disp.h>

#include "android_event.h"

typedef struct
{
	rdpClientContext common;

	ANDROID_EVENT_QUEUE* event_queue;
	HANDLE thread;

	BOOL is_connected;

	BOOL clipboardSync;
	wClipboard* clipboard;
	UINT32 numServerFormats;
	UINT32 requestedFormatId;
	HANDLE clipboardRequestEvent;
	CLIPRDR_FORMAT* serverFormats;
	CliprdrClientContext* cliprdr;
	UINT32 clipboardCapabilities;

	/* Display Control (MS-RDPEDISP): lets the window size drive the remote resolution */
	DispClientContext* disp;
	BOOL dispCapsReceived;
	/* a resize asked for before the server announced its capabilities */
	UINT32 dispPendingWidth;
	UINT32 dispPendingHeight;
	UINT32 dispPendingDesktopScale;
	UINT32 dispPendingDeviceScale;

	/* set while the session window is visible: long reconnect attempts wait for it */
	HANDLE foregroundEvent;
} androidContext;

FREERDP_LOCAL BOOL android_send_monitor_layout(androidContext* afc, UINT32 width, UINT32 height,
                                               UINT32 desktopScale, UINT32 deviceScale);

#endif /* FREERDP_CLIENT_ANDROID_FREERDP_H */
