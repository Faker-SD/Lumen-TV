package app.lumen.tv;

/**
 * What a Lutron Smart Hub asks of any program before its button is pressed: the published pairing certificate, the same
 * for everyone, from pylutron-caseta (github.com/gurumitts/pylutron-caseta, Apache License 2.0). It opens nothing by
 * itself: the hub gives a key of its own only once its button has been pressed.
 */
final class LutronKeys {
    /** Who a hub's own certificate is signed by while pairing: Caseta's, then RadioRA 3's and HomeWorks'. */
    static final String[] MAKERS = {
            "MIIEsjCCA5qgAwIBAgIBATANBgkqhkiG9w0BAQ0FADCBlzELMAkGA1UEBhMCVVMxFTATBgNVBAgTDFBlbm5zeWx2YW5pYTElMCMGA1UEChMcTH"
            + "V0cm9uIEVsZWN0cm9uaWNzIENvLiwgSW5jLjEUMBIGA1UEBxMLQ29vcGVyc2J1cmcxNDAyBgNVBAMTK0Nhc2V0YSBMb2NhbCBBY2Nlc3MgUHJv"
            + "dG9jb2wgQ2VydCBBdXRob3JpdHkwHhcNMTUxMDMxMDAwMDAwWhcNMzUxMDMxMDAwMDAwWjCBlzELMAkGA1UEBhMCVVMxFTATBgNVBAgTDFBlbm"
            + "5zeWx2YW5pYTElMCMGA1UEChMcTHV0cm9uIEVsZWN0cm9uaWNzIENvLiwgSW5jLjEUMBIGA1UEBxMLQ29vcGVyc2J1cmcxNDAyBgNVBAMTK0Nh"
            + "c2V0YSBMb2NhbCBBY2Nlc3MgUHJvdG9jb2wgQ2VydCBBdXRob3JpdHkwggEiMA0GCSqGSIb3DQEBAQUAA4IBDwAwggEKAoIBAQDamUREO0dENJ"
            + "xvxdbsDATdDFq+nXdbe62XJ4hIt15nrUolwv7S28M/6uPPFtRSJW9mwvk/OKDlz0G2D3jw6SdzV3I7tNzvDptvbAL2aDy9YNp9wTub/pLF6OND"
            + "a56gfAxsPQnMBwgoZlKqNQQsjykiyBv8FX42h3Nsa+Blq3hjnZEdOAkdn0rvCWD605c0+VWWOWm2vv7bwyOsfgsvCPxooAyBhTDeA0JPjVE/wH"
            + "PfiDF3WqA8JzWv4Ibvkg1g33oD6lG8LulWKDS9TPBYF+cvJ40aFPMreMoAQcrXuD15vaS7iWXKI+anVrBpqE6pRkwLhR+moFjv5GZ+9oP8eawz"
            + "AgMBAAGjggEFMIIBATAMBgNVHRMEBTADAQH/MB0GA1UdDgQWBBSB7qznOajKywOtZypVvV7ECAsgZjCBxAYDVR0jBIG8MIG5gBSB7qznOajKyw"
            + "OtZypVvV7ECAsgZqGBnaSBmjCBlzELMAkGA1UEBhMCVVMxFTATBgNVBAgTDFBlbm5zeWx2YW5pYTElMCMGA1UEChMcTHV0cm9uIEVsZWN0cm9u"
            + "aWNzIENvLiwgSW5jLjEUMBIGA1UEBxMLQ29vcGVyc2J1cmcxNDAyBgNVBAMTK0Nhc2V0YSBMb2NhbCBBY2Nlc3MgUHJvdG9jb2wgQ2VydCBBdX"
            + "Rob3JpdHmCAQEwCwYDVR0PBAQDAgG+MA0GCSqGSIb3DQEBDQUAA4IBAQB9UDVi2DQI7vHpF2Lape8SCtcdGEY/7BV4a3F+Xp9WxpE4bVtwoHlb"
            + "+HG4tYQk9LO7jReE3VBmzvmUaj+Y3xa25PSb+/q6U6MuY5OscyWo6ZGwtlsrWcP5xsey950WLwW6i8mfIkqFf6uTgPbUjLsOstB4p7PQVpFgS2"
            + "rP8h50Psue+XtUKRpR+JSBrHXKX9VuU/aM4PYexSvFWSHa2HEbjvp6ccPm53/9/EtOtzcUMNspKt3YzABAoQ5/69nebRtC5lWjFI0Ga6kvzKyu"
            + "/aZJXWqskHkMz+Mbnky8tP37NmVkMnmRLCfdCG0gHiq/C2tjWDfPQID6HY0szq38av5E",
            "MIIH5DCCBMygAwIBAgIJAKk++JqaJetSMA0GCSqGSIb3DQEBCwUAMH8xCzAJBgNVBAYTAlVTMQswCQYDVQQIDAJQQTELMAkGA1UEBwwCQ0IxHz"
            + "AdBgNVBAoMFkx1dHJvbiBFbGVjdHJvbmljcyBJbmMxHzAdBgNVBAsMFkx1dHJvbiBFbGVjdHJvbmljcyBJbmMxFDASBgNVBAMMC2x1dHJvbi1y"
            + "b290MB4XDTE2MDkyODE5NTk0MVoXDTM2MDkyMzE5NTk0MVowfzELMAkGA1UEBhMCVVMxCzAJBgNVBAgMAlBBMQswCQYDVQQHDAJDQjEfMB0GA1"
            + "UECgwWTHV0cm9uIEVsZWN0cm9uaWNzIEluYzEfMB0GA1UECwwWTHV0cm9uIEVsZWN0cm9uaWNzIEluYzEUMBIGA1UEAwwLbHV0cm9uLXJvb3Qw"
            + "ggMiMA0GCSqGSIb3DQEBAQUAA4IDDwAwggMKAoIDAQDBZbMODMzm+qpsOF5hhQ272GUlOaKzn5b5YxokSAoxY4TqQApb9/uRHIBuuGLntq0QhR"
            + "0Y3b0lXBeJWzWC6zscZJrheUKW+2aHVvU4ugPAAXK/WVI68adBSY1UP0BcO1paYrXONcuXQgdy2/GV1mo1b+bmjNFTzeDopkUoBxivBDZZ7B5v"
            + "FfbJSgSF47Xsz8cspCEUIaV1rZbaDYBzsimdvrKusJfZPci+Cx71sZuKunGTCgwHduYFsBfYRgTG1ihNEASi2++Er67AcabUGaqVQr/kIrUDsS"
            + "9jB6uaqPgMajjwXiZPDm82tTHobbKSav7aq+kSBNIFyvhK5y+vAWoGeZr5WK7n9EekO3x7LXc6XSCASuhzK6zquAGUBSQNEO3c7sZ1rIdNs1lB"
            + "SkCSxs+Bl8eEHO8kO20TqKzKF9bQtccNkFWtRKIhVLFxQt234P+XJtWvWKVOlkLCAo0QgDivFJQVnNKMHr2/CIsOLC+ZSWAYl0lZEJaszt7wjR"
            + "9cc7DRizq9aoKcGlPRvxzobFoQ4H0Z8vIRDQRUQWFaTTOGiEk7JKxqjXX8xuGZpoXWw8VX0gz3Y0Bz8sU58ZZbugmVjvnKKYzdueZ/9+FsaYX6"
            + "CKdJDANEJf+fqfkGXwQGt8Ns7SeG0JyCdJ4K2ECoOURYS4P1vSY140L9OldDjsW2qhpSBPHppfJ4rPRUu5J9Ux3AX4Mz+ibl6MS3wRpP1Rg+9T"
            + "LITK5o3AYrJO6oMsYrQkQvc+k20ocD7Iq0522iyw62/DpKMsPZXHNTT/rqzIihkaZaR8aaZOgAKi5o398mcfsuv42f8DriYc0Gr+3btiDU7rIN"
            + "qM935YNIABBDtVT9Ybc5uPHawXLmAIx2yLjqYaRDhr01Sql6WGy8Y0HcI5lM1pw4Vpx+VKWG/QdORGtZgKySGZ0+9bY9cRN9IBFz4J60xoqx0M"
            + "sM5o6FqVDypDCB32KaobVZSAnHifwEGtJJimNIzHpYjGCTzBHSpuZcvV2dVAuPTHzck37ifpNTUFUCAwEAAaNjMGEwHQYDVR0OBBYEFErb2SmG"
            + "kh+4kYe2twSie5+xaqRsMB8GA1UdIwQYMBaAFErb2SmGkh+4kYe2twSie5+xaqRsMA8GA1UdEwEB/wQFMAMBAf8wDgYDVR0PAQH/BAQDAgGGMA"
            + "0GCSqGSIb3DQEBCwUAA4IDAQAP9t0STrn0xENQEDNwRMQUBYTA/r7BmzXX6b0Ip6HW7QNmTkFc5pUbKT86v6g8cJ7ls96JwdTu1kRQt4Qpbyvz"
            + "p2p5YlRFnm3NTVVdcffcZNo95x9Z/1Cv5xZgw0OKODwPBJLCyq5ET4W6WrIZucRVBs035YXIN+z3EzCxBj6O1lcjOTTHSFFRjI3t3AGdkFo7tC"
            + "Bu5TFlNEFfmaqjse140vfGWJpRKyOT4ahzXLcVxzfg/SKRID3Q2Rop4KqLNCddzz+UM+IiwyFkOfjrXWStW46cLUzM1k5GRrl0aBg5oqMCBY4/"
            + "Eeh3W0ZATsxxfg2Ly4FIO5d7/xiZqARFuurYe/2PSzVSPIKQrPVjDEekD+qQ0bRRQGvLKBiMhYZHwnz/OEQl21PNp5rksuFjKG4/PimQ8V96jp"
            + "bzzsOZuic3aScszgNUPbdI0LYjCQ8xCOFPpFC4x1+rGubRjKEuGCvvYErVkX9rQlFRGPOp+k8bYTlIUKZeNsuLKiZ4VH5+ZUAIf94DHayoo/Sv"
            + "BsQ5Qizb17KVRKil+vidUkMtndrNtjr3GWmH+nknPhRXBlekUy3dgRvTE8RFDOG9TYAN1Bs/uMgNc8Sg5Yz0SG96SLXVer2zsjmQ7tf96s+UVv"
            + "rr+wlL7jSJCfJo6gaUQh1sD3umPXDS+Fq+J7tiRwOvP3cejo8dLyhesDunFGIHlKmUCIwS/3Kzvd9OtAJMsmV9Q2B1dXudJloj6ADaAmVvhI/e"
            + "MUncL9sXMJZH3CCorh2OSZt0vtdA59osgDSMrsQZSMrtovrKgeFmP1Z0ENvo90Zenm7Bjn6Hw3Y/GebIgSgoc149ElxjN4nagIqSJJHRrYq85s"
            + "jTUSESvQUL1oi4R/VU+qMIRSHju/ZMbkqONDohUc7/pg5rnLTZnnaQ09KvdF0yySx3hYph7L7MZWV/tF7O7yj1egRKh7lTrgZOI7EiN4DPfTTp"
            + "XoWVmIpiB/ouKp6uZ/Zrq00WthT8lUaBsFYaC3FDkkcxwdkklJ+cvdbUdsU="
    };
    static final String CERT = "MIIECjCCAvKgAwIBAgIBAzANBgkqhkiG9w0BAQ0FADCBlzELMAkGA1UEBhMCVVMxFTATBgNVBAgTDFBlbm5zeWx2YW5pYTElMCMGA1UEChMcTH"
            + "V0cm9uIEVsZWN0cm9uaWNzIENvLiwgSW5jLjEUMBIGA1UEBxMLQ29vcGVyc2J1cmcxNDAyBgNVBAMTK0Nhc2V0YSBMb2NhbCBBY2Nlc3MgUHJv"
            + "dG9jb2wgQ2VydCBBdXRob3JpdHkwHhcNMTUxMDMxMDAwMDAwWhcNMzUxMDMxMDAwMDAwWjB+MQswCQYDVQQGEwJVUzEVMBMGA1UECBMMUGVubn"
            + "N5bHZhbmlhMSUwIwYDVQQKExxMdXRyb24gRWxlY3Ryb25pY3MgQ28uLCBJbmMuMRQwEgYDVQQHEwtDb29wZXJzYnVyZzEbMBkGA1UEAxMSQ2Fz"
            + "ZXRhIEFwcGxpY2F0aW9uMIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEAyAOELqTwWNkF8ofSYJ9QkOHAYMmkVSRjVvZU2AqFfaZYCf"
            + "WLoors7EBeQrsuGyojqxCbtRUdl2NQrkPrGVw9cp4qsK54H8ntVadNsYi7KAfDW8bHQNf3hzfcpe8ycXcdVPZram6WpM9P7oS36jV2DLU59A/O"
            + "GkcO5AkC0v5ESqzab3qaV3ZvELP6qSt5K4MaJmm8lZT26deHU7Nw3kR8fv41qAFe/B0NV7IT+hN+cn6uJBxG5IdAimr4Kl+vTW9tb+/Hh+f+pQ"
            + "8EzzyWyEELRp2C72MsmONarnomei0W7dVYbsgxUNFXLZiXBdtNjPCMv1u6ZnhmQMIu9Fhjtz18LwIDAQABo3kwdzAJBgNVHRMEAjAAMB0GA1Ud"
            + "DgQWBBTiN03yqw/BWK/jgf6FNCZ8D+SgwDAfBgNVHSMEGDAWgBSB7qznOajKywOtZypVvV7ECAsgZjALBgNVHQ8EBAMCBaAwHQYDVR0lBBYwFA"
            + "YIKwYBBQUHAwEGCCsGAQUFBwMCMA0GCSqGSIb3DQEBDQUAA4IBAQABdgPkGvuSBCwWVGO/uzFEIyRius/BF/EOZ7hMuZluaF05/FT5PYPWg+UF"
            + "PORUevB6EHyfezv+XLLpcHkj37sxhXdDKB4rrQPNDY8wzS9DAqF4WQtGMdY8W9z0gDzajrXRbXkYLDEXnouUWA8+AblROl1Jr2GlUsVujI6NE6"
            + "Yz5JcJzDLVYx7pNZkhYcmEnKZ30+ICq6+0GNKMW+irogm1WkyFp4NHiMCQ6D2UMAIMfeI4xsamcaGquzVMxmb+Py8gmgtjbpnO8ZAHV6x3BG04"
            + "zcaHRDOqyA4g+Xhhbxp291c8B31ZKg0R+JaGyy6ZpE5UPLVyUtLlN93V2V8n66kR";
    static final String KEY = "MIIEpQIBAAKCAQEAyAOELqTwWNkF8ofSYJ9QkOHAYMmkVSRjVvZU2AqFfaZYCfWLoors7EBeQrsuGyojqxCbtRUdl2NQrkPrGVw9cp4qsK54H8"
            + "ntVadNsYi7KAfDW8bHQNf3hzfcpe8ycXcdVPZram6WpM9P7oS36jV2DLU59A/OGkcO5AkC0v5ESqzab3qaV3ZvELP6qSt5K4MaJmm8lZT26deH"
            + "U7Nw3kR8fv41qAFe/B0NV7IT+hN+cn6uJBxG5IdAimr4Kl+vTW9tb+/Hh+f+pQ8EzzyWyEELRp2C72MsmONarnomei0W7dVYbsgxUNFXLZiXBd"
            + "tNjPCMv1u6ZnhmQMIu9Fhjtz18LwIDAQABAoIBAQCXDtDNyZQcBgwP17RzdN8MDPOWJbQO+aRtES2S3J9k/jSPkPscj3/QDe0iyOtRaMn3cFuo"
            + "r4HhzAgrFPCB/sAJyJrFRX9DwuWUQv7SjkmLOhG5Rq9FsdYoMXBbggO+3g8xE8qcX1k2r7vWkDW2lRnLDzPtt+IYxoHgh02yvIYnPn1VLuryM0"
            + "+7eUrTVmdHQ1IGS5RRAGvtoFjf4QhkkwLzZzCBly/iUDtNiincwRx7wUG60c4ZYu/uBbdJKT+8NcDLnh6lZyJIpGnsjjZvvYA9kgCB2QgQ0sdv"
            + "m0rA31cbc72Y2lNdtE30DJHCQz/K3X7T0PlfR191NMiXE7h2I/oBAoGBAPor1TqsQK0tT5CftdN6j49gtHcPXVoJQNhPyQldKXADIy8PVGnnup"
            + "G3y6wrKEb0w8BwaZgLAtqOO/TGPuLLFQ7Ln00nEVsCfWYs13IzXjCCR0daOvcF3FCb0IT/HHym3ebtk9gvFY8Y9AcV/GMH5WkAufWxAbB7J82M"
            + "//afSghPAoGBAMysg9D0FYO/BDimcBbUBpGh7ec+XLPaB2cPM6PtXzMDmkqy858sTNBLLEDLl+B9yINiFYcxpR7viNDAWtilVGKwkU3hM514k+"
            + "xrEr7jJraLzd0j5mjp55dnmH0MH0APjEV0qum+mIJmWXlkfKKIiIDgr6+FwIiF5ttSbX1NwnYhAoGAMRvjqrXfqF8prEk9xzra7ZldM7YHbEI+"
            + "wXfADh+En+FtybInrvZ3UF2VFMIQEQXBW4h1ogwfTkn3iRBVje2xv4rHRbzykjwF48XPsTJWPg2E8oPK6Wz0F7rOjx0JOYsEKm3exORRRhru5G"
            + "kzdzk4lok29/z8SOmUIayZHo+cV88CgYEAgPsmhoOLG19A9cJNWNV83kHBfryaBu0bRSMbU+6+05MtpG1pgaGVNp5o4NxsdZhOyB0DnBL5D6m7"
            + "+nF9zpFBwH+s0ftdX5sg/Rfs1Eapmtg3f2ikRvFAdPVf7024U9J4fzyqiGsICQUe1ZUxxetsumrdzCrpzh80AHrNbO2X4oECgYEAxoVXNMdFH5"
            + "vaTo3X/mOaCi0/j7tOgThvGh0bWcRVIm/6ho1HXk+o+kY8ld0vCa7VvqT+iwPt+7x96qesVPyWQN3+uLz9oL3hMOaXCpo+5w8U2QxjinoduHnN"
            + "jMTXCVxNy4tkARwLRwI+1aV5PMzFSi+HyuWmBaWOe19uz3SFbYs=";

    private LutronKeys() { }
}
