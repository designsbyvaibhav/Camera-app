package com.designsbyvaibhav.camera

import java.util.Base64

// The colours of Warm, measured from the owner's own edit: docs/warm.cube, rounded to whole colours.
// 13 steps of red, then green, then blue, with the colour each becomes.
const val STEPS = 13
val WARM: ByteArray = Base64.getDecoder().decode(
    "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" +
    "ff9kkP9do/9VtP9Mw/9C0v054PUv7O0l+OQb/9sSQ/95V/9zav9sff9lkP9eov9Ws/9Ow/9F0/874f8x7/8n/fwd//MTRf96WP9za/9tff9mkP9fof9Ysv9Pw/9H0/8+4/808v8p//8e//8TAAB+GQB1OQBtWABn" +
    "cwBkiAdjmRBjpRhkrx1htR1duBhYuhFTuwtPBSiIHiF9ORpyVhZocRVihxhfmiBeqClesSpZtylWuSRRux9NvRtLEFWPJUuHOz96VDRoby5fhytbmy9YqzdWtDdSuDVQuzFLvC5JwC1HG3+ULnWNQmmCVFNlb0td" +
    "iUZan0ZVsElRuElOvEVIwENEwkFFxj9DI6OVOJuNTJGDXnxvc29ijGhbo2RVsV5Qu15NwVpGxldAylU/z1M9KcGUP7mMVLCDaJ90fZJnkIleoIBWsHhPvXNLxnFGzW5A02s72Wg4LtyTRNKLWsiCcL13hrNsm6pj" +
    "p59YtphQwY1IzIhD04U+2oI54X0zMfORSOqKXuGCddh6i89wn8Znrr1dvLZUyq9M06VB2p464pk16pMwNP+QS/+JYfiCePB7jehzoOBqsdhhwNBXzclO2cFD4bg66bEz8aouNv+OTf+IY/+Cef98jv90ofhssvBj" +
    "wehaz+FQ29lG5tE978k1+MEtOf+NTv+IZP+Cef98jv91oP9usv9lwv9c0PlT3fFJ6ulA9eE2/9ktO/+MUP+HZf+Cef98jf92oP9vsv9nwv9f0f9W3/9M7f9D+fk4//EuPf+LUf+GZv+Bef98jf92oP9wsf9pwv9h" +
    "0v9Z4f9P8P9F/v87//8wAACUFwCMMwCFTgCAZgB9fAR7jQx7nBN6pxh4rxh1tRVxuRBsvQtoBCSdGx6TMxmJTBWAZRR6exd3jx12nyR1qyhzsyhwtyRsuyBovxxlDlClIEaaNTuOSzJ/ZCx2fCtzkS5xozRwsDlu" +
    "tzhruzVovTFlwi5iF3iqJW2gOF+SS098ZUh0f0VylEJup0Rrt05rvExowEdjw0Nhx0BeHpyrLpGiQISWU3ODaWp5hWd1nGFwrVtqumFrwWFmxlxgylhcz1RYJLyrN7KiSqaZXpeLc41/ioh6oIFzsntuvXlrxnZl" +
    "zHFf0m1Y2GhTKNipPc6iUsSaaLmRf66Gk6Z9oZx0sJZtv49nyYli0YZc2IJV4H1OK/GnQeihWN+bb9WThsuKmsKBqrl3tbBuw6lnzaBd1ppX3pdR55NLLP+lRP+gW/eacu6UiOWMndyDrtN6u8pxyMNo1b1f3rVX" +
    "5q9Q7qlJLv+jRv+eXf+ZdP+UifyNnfSFr+t8vuNzzNxq2NVi485Z7MdQ9MBIMP+hR/+cXv+YdP+Tiv+Nnv+GsP9+wPx2zvRt2+1l5uZb8d5S+tdIMv+fSf+bX/+Wdf+Siv+Nnv+HsP+Awf940P9w3v9o6v1e9fZU" +
    "/+5KNP+dSv+ZYP+Vdf+Qiv+Mnv+Hsf+Bwv970v9z4P9q7v9h+v9X//9MAACnFQChLgCbRQCXXACTcAGRggiQkg2PnxGNqhKLshGIug6FwQuCBCCuGRylLxidRRWWWxSQcRaNhRqLlh+LpCOJrySItyOFvSCCxB1/" +
    "DUm0HUCqLzifRDGUWy2NciyJhy2HmjGHqTaGtDeEuzaCwTN/yDB8Fm+4IGSuMFehRE2TXEeLdUWHi0KFnkOEr0qEukyCwUp/x0Z8zUJ4HZO6J4ixNXmlR2uUYGWLe2OJkl+GpVuDtWGEwGKCx19+zVt401ZzIbW8" +
    "L6m0P52qUpGeaIaPg4SPmn+LrXmFvHuFxnuEzXV902912mlvI9O8Ncm1Sb+vYLSndaeciaGTnp2PsJiJv5aJypSH0Yp72YNy4X5qJO26OeS1T9yxZtKrfcejkr2YpraRsa6Iv6mEy6N/1Z123phv55NoJf+4PP20" +
    "U/SwauurgeGkltabqc2StsaKwr+Czrl72rN0465t7almJv+2Pv+zVf+vbP+qg/ikme+dq+aVu96MyNiF1NF938p26cVu8r9lKP+zP/+wV/+tbv+ohf+kmv+drf6WvvePzPCH2emA4+N47dxu9tZlKf+xQf+uWf+q" +
    "cP+nhv+im/+er/+YwP+Rz/+K3P+C6Pp58vNw++xmK/+uQ/+rWv+ocf+lh/+hnf+esP+Zwv+T0v+M4P+E7P979/9y//9oAAC3EwCzKQCuPgCrUwCoZgCmeQOkiQejmAqipQygsQyfvAydxgybBB29Fxq2KxevPxWp" +
    "UxWlaBaiexigjRyfnR+fqyCetiGcwCCayh+YDUPBGzy4LDavPzGoVC6iai2ffy6dkjCcozOcsDWbvDWaxTSYzzKVF2fEIF+7LVWxP02nVkigbUacg0Wbl0aaqEmatkuawUqYy0iV1EWSHorHJ4G+MHW0QWqoWGSg" +
    "cmGciV+bnV6ar2CavWGZx2CX0FyT2ViPIK7KK6PCOJe5SIquXYOkd3+fkHydpXmatnmaw3qbzXaX1nGR3myLH87MLsPFQLm/VK+4aaOuepqklZmiqpOdvJCayZKd0oyW24WO5ICIHunLMeDHRdjDWtDAcsO3hras" +
    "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"
)
