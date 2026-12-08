package org.schabi.newpipe.extractor.downloader;
public abstract class Downloader { public abstract Response execute(Request request) throws java.io.IOException, org.schabi.newpipe.extractor.exceptions.ReCaptchaException; }
