package com.freerdp.freerdpcore.presentation;

import android.app.Activity;
import android.app.AlertDialog;
import android.text.format.DateFormat;

import com.freerdp.freerdpcore.R;

import java.security.cert.X509Certificate;

/** Asks whether to trust a server certificate; shared by the RDP and VNC windows. */
public final class CertificateDialog
{
	public static final int REJECT = 0;
	/** accept and remember */
	public static final int ALWAYS = 1;
	/** accept for this session only */
	public static final int ONCE = 2;

	public interface Listener
	{
		void onCertificateAnswer(int answer);
	}

	private CertificateDialog()
	{
	}

	/** {@code certificate} may be null when only the fingerprint is known. */
	public static AlertDialog show(Activity activity, String server, X509Certificate certificate,
	                               String fingerprint, boolean changed, Listener listener)
	{
		StringBuilder text = new StringBuilder(activity.getString(
		    changed ? R.string.cert_changed_message : R.string.cert_new_message, server));
		text.append("\n\n");
		if (certificate != null)
			text.append(activity.getString(
			            R.string.cert_details, certificate.getSubjectX500Principal().getName(),
			            certificate.getIssuerX500Principal().getName(),
			            DateFormat.getDateFormat(activity).format(certificate.getNotAfter())))
			    .append('\n');
		text.append("SHA-256: ").append(fingerprint);
		text.append("\n\n").append(activity.getString(R.string.cert_settings_hint));

		return new AlertDialog.Builder(activity)
		    .setTitle(changed ? R.string.cert_changed_title : R.string.cert_new_title)
		    .setMessage(text)
		    .setCancelable(false)
		    .setPositiveButton(R.string.cert_always, (d, w) -> listener.onCertificateAnswer(ALWAYS))
		    // long labels make Android stack the buttons in this order
		    .setNegativeButton(R.string.cert_once, (d, w) -> listener.onCertificateAnswer(ONCE))
		    .setNeutralButton(R.string.cancel, (d, w) -> listener.onCertificateAnswer(REJECT))
		    .show();
	}
}
